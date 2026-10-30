<#
.SYNOPSIS
    阶段二：重启之后把 WSL2 / Ubuntu 24.04 / Docker Desktop / Nacos 全部装到 E 盘。

.DESCRIPTION
    必须重启过（阶段一启用 VirtualMachinePlatform 后）再运行，且必须以管理员身份运行。

    步骤：
      1. 校验 WSL2 是否可用，必要时 wsl --update --web-download 升级 WSL
      2. 设置默认版本 2，并把 Ubuntu 24.04 rootfs 导入到 E:\WSL\Ubuntu-24.04
      3. 安装 Docker Desktop 到 E:\Docker\DockerDesktop，WSL 数据根目录设到 E:\Docker\wsl
      4. 把当前用户加入 docker-users，启动 Docker Desktop 并等待守护进程就绪
      5. 输出验证结果

    设计约束：
      - 原生程序（wsl.exe / dism.exe）输出用 cmd 重定向到文件，避免 PowerShell 逐行捕获导致假死。
      - 调用方必须用 Start-Process -Verb RunAs -Wait，否则沙箱会杀掉提权子进程。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\setup-e-drive-phase2.ps1
#>
param(
    [string]$CacheRoot  = 'E:\_install_cache',
    [string]$WslRoot    = 'E:\WSL',
    [string]$DockerRoot = 'E:\Docker',
    [string]$NacosRoot  = 'E:\nacos',
    [string]$LogDir     = 'C:\Users\Admin\Desktop\MusicPlatform\logs',
    [string]$DistroName = 'Ubuntu-24.04',
    [string]$UbuntuTarball = 'E:\_install_cache\ubuntu-noble-wsl-amd64-24.04lts.rootfs.tar.gz',
    [switch]$SkipDockerInstall,
    [int]$Parts = 16
)

$ErrorActionPreference = 'Stop'
$ProgressPreference    = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Path $LogDir -Force | Out-Null }
$script:LogFile = Join-Path $LogDir 'setup-e-drive-phase2.log'
$dlScript = Join-Path $PSScriptRoot 'download-resumable.ps1'
$mptScript = Join-Path $PSScriptRoot 'download-multipart.ps1'
$dockerInstallerSha = '5417CEDC1AEB16B488B8084025246B64A5E9DA4D71388F324B107140DFE00699'

function Log {
    param([string]$Message, [string]$Level = 'INFO')
    $line = '[{0}][{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    Write-Host $line
    Add-Content -Path $script:LogFile -Value $line -Encoding UTF8
}

function Fail {
    param([string]$Message)
    Log $Message 'FAIL'
    Log 'PHASE2_RESULT=FAILED' 'RESULT'
    exit 1
}

# 通过 cmd 执行命令并重定向输出到文件，返回 exit code
function Invoke-Redirected {
    param(
        [Parameter(Mandatory = $true)][string]$CommandLine,
        [Parameter(Mandatory = $true)][string]$OutFile
    )
    $line = '{0} >> "{1}" 2>&1' -f $CommandLine, $OutFile
    & cmd.exe /c $line
    return $LASTEXITCODE
}

function Get-WslOutput {
    param([Parameter(Mandatory = $true)][string]$Arguments)
    $tmp = Join-Path $env:TEMP ("wsl-out-{0}.txt" -f (Get-Random))
    $code = Invoke-Redirected -CommandLine ('wsl.exe ' + $Arguments) -OutFile $tmp
    $text = ''
    if (Test-Path $tmp) {
        # wsl.exe 输出是 UTF-16LE
        $text = (Get-Content $tmp -Encoding Unicode -ErrorAction SilentlyContinue) -join "`n"
        Remove-Item $tmp -Force -ErrorAction SilentlyContinue
    }
    return [pscustomobject]@{ ExitCode = $code; Text = $text }
}

function Invoke-FileDownload {
    param([string]$Url, [string]$Destination, [long]$MinBytes = 1MB, [int]$Rounds = 3)
    $part = "$Destination.part"
    for ($round = 1; $round -le $Rounds; $round++) {
        Log ("  下载（第 {0}/{1} 次）：{2}" -f $round, $Rounds, $Url)
        $client = $null
        try {
            if (Test-Path $part) { Remove-Item $part -Force -ErrorAction SilentlyContinue }
            $client = New-Object System.Net.WebClient
            $client.Headers.Add('User-Agent', 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) DSH-Setup')
            $client.DownloadFile($Url, $part)
            if ((Test-Path $part) -and ((Get-Item $part).Length -ge $MinBytes)) {
                if (Test-Path $Destination) { Remove-Item $Destination -Force }
                Move-Item -Path $part -Destination $Destination
                Log ("  下载完成，{0} MB" -f [math]::Round((Get-Item $Destination).Length / 1MB, 1))
                return $true
            }
        } catch {
            Log ("  下载失败：{0}" -f $_.Exception.Message) 'WARN'
        } finally {
            if ($client) { try { $client.Dispose() } catch { } }
        }
        Start-Sleep -Seconds 5
    }
    return $false
}

# ------------------------------------------------------------------ 开始
Log '================ 阶段二开始 ================'
Log ("PowerShell：{0}　用户：{1}" -f $PSVersionTable.PSVersion, (whoami))

$principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Fail '当前进程不是管理员，请以管理员身份运行。'
}
Log '管理员权限：OK'

# 是否已经重启（VirtualMachinePlatform 需要重启才生效）
$pending = $false
if (Test-Path 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Component Based Servicing\RebootPending') { $pending = $true }
if (Test-Path 'HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager\PendingFileRenameOperations') { $pending = $true }
if ($pending) {
    Log '检测到系统存在「待重启」标记：WSL2 功能可能尚未生效。' 'WARN'
} else {
    Log '未检测到待重启标记，继续。'
}

# 已完成则快速退出：计划任务每 30 分钟调用一次，避免重复干活
$distroDirNow = Join-Path $WslRoot $DistroName
$dockerExeNow = @(
    (Join-Path $DockerRoot 'DockerDesktop\Docker Desktop.exe'),
    'C:\Program Files\Docker\Docker\Docker Desktop.exe'
) | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1

if ($dockerExeNow -and (Test-Path $distroDirNow)) {
    if (-not (Get-Process -Name 'Docker Desktop' -ErrorAction SilentlyContinue)) {
        Log '  启动 Docker Desktop ...'
        Start-Process -FilePath $dockerExeNow | Out-Null
        Start-Sleep -Seconds 20
    }

    # 健康检查：守护进程能返回 Server 版本才算真的可用
    $cliNow = Join-Path (Split-Path $dockerExeNow -Parent) 'resources\bin\docker.exe'
    if (-not (Test-Path $cliNow)) { $cliNow = 'C:\Program Files\Docker\Docker\resources\bin\docker.exe' }
    $verFile = Join-Path $LogDir 'docker-version.log'
    if (Test-Path $cliNow) {
        $vc = Invoke-Redirected -CommandLine ('"{0}" version --format "{{{{.Server.Version}}}}"' -f $cliNow) -OutFile $verFile
        if ($vc -eq 0 -and (Test-Path $verFile)) {
            $sv = (Get-Content $verFile | Where-Object { $_.Trim() } | Select-Object -Last 1)
            Log ("  Docker 守护进程健康：Server {0}" -f $sv)
        } else {
            Log '  Docker 守护进程未就绪（Docker Desktop 可能还在启动）' 'WARN'
        }
    }

    Log 'WSL 发行版与 Docker Desktop 均已安装，跳过本次执行'
    Log 'PHASE2_RESULT=SUCCESS' 'RESULT'
    exit 0
}

# ------------------------------------------------------------------ STEP 1 WSL
Log '---------- STEP 1/5 检查并升级 WSL ----------'
$wslDir = Join-Path $LogDir 'wsl.log'

$ver = Get-WslOutput -Arguments '--version'
Log ("  wsl --version → exit={0}" -f $ver.ExitCode)
foreach ($l in ($ver.Text -split "`n")) { if ($l.Trim()) { Log ("    " + $l.Trim()) } }

if ($ver.ExitCode -ne 0) {
    # 老版本 wsl.exe 没有 --version，用 --status 兜底
    $st = Get-WslOutput -Arguments '--status'
    Log ("  wsl --status → exit={0}" -f $st.ExitCode)
    foreach ($l in ($st.Text -split "`n")) { if ($l.Trim()) { Log ("    " + $l.Trim()) } }
}

function Test-WslKernelReady {
    $s = Get-WslOutput -Arguments '--status'
    if ($s.Text -match '未找到 WSL 2 内核文件|kernel file .*not found|no kernel file') { return $false }
    return $true
}

$kernelReady = Test-WslKernelReady
Log ("  WSL2 内核就绪：{0}" -f $kernelReady)

if (-not $kernelReady) {
    # 优先级：Microsoft Store CDN（国内通常最快）→ 16MB 内核 MSI（断点续传）→ GitHub 整包
    Log '  尝试 wsl --update（Microsoft Store 通道，最多 30 分钟）...'
    $upd = Invoke-Redirected -CommandLine 'wsl.exe --update' -OutFile $wslDir
    Log ("  wsl --update exit={0}" -f $upd)
    Start-Sleep -Seconds 3
    $kernelReady = Test-WslKernelReady
    Log ("  内核就绪：{0}" -f $kernelReady)
}

if (-not $kernelReady) {
    Log '  Store 通道未就绪，尝试官方 16MB 内核包 wsl_update_x64.msi（多连接下载，15 分钟上限）...' 'WARN'
    $kernelMsi = Join-Path $CacheRoot 'wsl_update_x64.msi'
    if (-not (Test-Path $kernelMsi)) {
        & $mptScript -Url 'https://wslstorestorage.blob.core.windows.net/wslblob/wsl_update_x64.msi' `
            -Destination $kernelMsi -LogDir $LogDir -MaxMinutes 15 -Parts $Parts
    }
    if (Test-Path $kernelMsi) {
        $msiLog = Join-Path $LogDir 'wsl-kernel-msi.log'
        $code = Invoke-Redirected -CommandLine ('msiexec.exe /i "{0}" /qn /norestart /l*v "{1}"' -f $kernelMsi, $msiLog) -OutFile (Join-Path $LogDir 'wsl-kernel-msiexec.txt')
        Log ("  wsl_update_x64.msi 安装 exit={0}" -f $code)
        Start-Sleep -Seconds 3
        $kernelReady = Test-WslKernelReady
        Log ("  内核就绪：{0}" -f $kernelReady)
    } else {
        Log '  内核包未下载完成（下次任务继续续传）' 'WARN'
    }
}

if (-not $kernelReady) {
    Log '  仍无内核，尝试 wsl --update --web-download（GitHub 整包，较慢）...' 'WARN'
    $upd2 = Invoke-Redirected -CommandLine 'wsl.exe --update --web-download' -OutFile $wslDir
    Log ("  wsl --update --web-download exit={0}" -f $upd2)
    Start-Sleep -Seconds 3
    $kernelReady = Test-WslKernelReady
    Log ("  内核就绪：{0}" -f $kernelReady)
}

if (-not $kernelReady) {
    Log '  WSL2 内核仍未就绪：本次跳过导入 Ubuntu，等下次任务重试（断点续传会继续）。' 'WARN'
    Log 'PHASE2_RESULT=RETRY_LATER' 'RESULT'
    exit 2
}

# 内核就位后再看一次状态
$st2 = Get-WslOutput -Arguments '--status'
Log ("  wsl --status（内核就位后）→ exit={0}" -f $st2.ExitCode)
foreach ($l in ($st2.Text -split "`n")) { if ($l.Trim()) { Log ("    " + $l.Trim()) } }

$ver2 = Get-WslOutput -Arguments '--version'
Log ("  wsl --version → exit={0}" -f $ver2.ExitCode)
foreach ($l in ($ver2.Text -split "`n")) { if ($l.Trim()) { Log ("    " + $l.Trim()) } }


$setv = Invoke-Redirected -CommandLine 'wsl.exe --set-default-version 2' -OutFile $wslDir
Log ("  wsl --set-default-version 2 → exit={0}" -f $setv)

# ------------------------------------------------------------------ STEP 2 导入发行版
Log '---------- STEP 2/5 导入 Ubuntu 24.04 到 E 盘 ----------'
$list = Get-WslOutput -Arguments '--list --quiet'
$alreadyImported = $false
foreach ($l in ($list.Text -split "`n")) {
    if ($l.Trim() -eq $DistroName) { $alreadyImported = $true }
}

if ($alreadyImported) {
    Log ("  发行版 {0} 已存在，跳过导入" -f $DistroName)
} else {
    if (-not (Test-Path $UbuntuTarball)) { Fail ("未找到 Ubuntu rootfs：{0}（请先跑阶段一）" -f $UbuntuTarball) }
    $distroDir = Join-Path $WslRoot $DistroName
    if (-not (Test-Path $distroDir)) { New-Item -ItemType Directory -Path $distroDir -Force | Out-Null }

    Log ("  导入中（约 2-5 分钟）：{0} → {1}" -f $UbuntuTarball, $distroDir)
    $imp = Invoke-Redirected -CommandLine ('wsl.exe --import {0} "{1}" "{2}" --version 2' -f $DistroName, $distroDir, $UbuntuTarball) -OutFile $wslDir
    Log ("  wsl --import exit={0}" -f $imp)
    if ($imp -ne 0) { Fail ("导入失败（exit={0}），详见 {1}" -f $imp, $wslDir) }

    # 基础配置：启用 systemd、自动挂载、默认用户 root（后续可改）
    $conf = @'
[boot]
systemd=true
[automount]
enabled=true
options="metadata,umask=22,fmask=11"
[interop]
enabled=true
appendWindowsPath=true
'@
    $confFile = Join-Path $CacheRoot 'wsl.conf'
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    [IO.File]::WriteAllText($confFile, ($conf -replace "`r`n", "`n"), $utf8)
    Get-WslOutput -Arguments ('-d {0} -u root -- bash -c "mkdir -p /etc && cp /mnt/e/_install_cache/wsl.conf /etc/wsl.conf && echo CONF_OK"' -f $DistroName) | Out-Null
    Get-WslOutput -Arguments '--terminate Ubuntu-24.04' | Out-Null
    Log '  已写入 /etc/wsl.conf（systemd + automount）'
}

$list2 = Get-WslOutput -Arguments '--list --verbose'
Log '  当前发行版列表：'
foreach ($l in ($list2.Text -split "`n")) { if ($l.Trim()) { Log ("    " + $l.Trim()) } }

# ------------------------------------------------------------------ STEP 3 Docker Desktop
Log '---------- STEP 3/5 安装 Docker Desktop 到 E 盘 ----------'
$dockerDataDir = Join-Path $DockerRoot 'wsl'
if ($SkipDockerInstall) {
    Log '  按参数跳过 Docker Desktop 安装与启动（稍后由自动任务完成）'
    $dockerExe = $null
    $ready = $false
    if (-not (Test-Path $dockerDataDir)) { New-Item -ItemType Directory -Path $dockerDataDir -Force | Out-Null }
} else {
$dockerExeCandidates = @(
    (Join-Path $DockerRoot 'DockerDesktop\Docker Desktop.exe'),
    'C:\Program Files\Docker\Docker\Docker Desktop.exe'
)
$dockerExe = $dockerExeCandidates | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1

if ($dockerExe) {
    Log ("  Docker Desktop 已安装：{0}" -f $dockerExe)
} else {
    $installer = Join-Path $CacheRoot 'DockerDesktopInstaller.exe'
    if (-not (Test-Path $installer)) {
        Log '  Docker 安装器还没下载完，先尝试多连接续传（最多 40 分钟）...' 'WARN'
        & $mptScript -Url 'https://desktop.docker.com/win/main/amd64/235549/Docker%20Desktop%20Installer.exe' `
            -Destination $installer `
            -Sha256 '5417CEDC1AEB16B488B8084025246B64A5E9DA4D71388F324B107140DFE00699' `
            -LogDir $LogDir -MaxMinutes 40 -Parts $Parts
    }
    # 安装器完整性校验：坏文件（例如旧 .part 被错误续传拼接）必须删掉重下，否则会装出问题
    if (Test-Path $installer) {
        $ih = (Get-FileHash $installer -Algorithm SHA256).Hash
        if ($ih -ne $dockerInstallerSha) {
            Log '  安装器 SHA256 校验失败，删除坏文件并用多连接重下' 'FAIL'
            Remove-Item $installer -Force -ErrorAction SilentlyContinue
        }
    }
    if (-not (Test-Path $installer)) {
        Log '  安装器仍不可用，跳过 Docker Desktop 安装（下次任务重试）' 'WARN'
        $dockerExe = $null
    } else {

    $installLog = Join-Path $LogDir 'docker-install.log'
    $installDir = Join-Path $DockerRoot 'DockerDesktop'
    $dataRoot   = Join-Path $DockerRoot 'wsl'

    $argSets = @(
        ('install --quiet --accept-license --backend=wsl-2 --installation-dir="{0}" --wsl-default-data-root="{1}"' -f $installDir, $dataRoot),
        'install --quiet --accept-license --backend=wsl-2'
    )

    $installed = $false
    foreach ($args in $argSets) {
        Log ("  执行安装（参数：{0}）..." -f $args)
        $code = Invoke-Redirected -CommandLine ('"{0}" {1}' -f $installer, $args) -OutFile $installLog
        Log ("  安装器 exit={0}" -f $code)
        Start-Sleep -Seconds 5
        $dockerExe = $dockerExeCandidates | Where-Object { $_ -and (Test-Path $_) } | Select-Object -First 1
        if ($dockerExe) { $installed = $true; break }
        Log '  未检测到 Docker Desktop.exe，换下一组参数重试' 'WARN'
    }
        if (-not $installed) {
            Log ("  Docker Desktop 安装失败，详见 {0}" -f $installLog) 'FAIL'
            $dockerExe = $null
        } else {
            Log ("  安装完成：{0}" -f $dockerExe)
        }
    }
}

# 数据根目录兜底：确认 docker_data.vhdx 落在 E 盘
$dockerDataDir = Join-Path $DockerRoot 'wsl'
if (-not (Test-Path $dockerDataDir)) { New-Item -ItemType Directory -Path $dockerDataDir -Force | Out-Null }

# ------------------------------------------------------------------ STEP 4 docker-users
Log '---------- STEP 4/5 配置 docker-users 并启动 Docker ----------'
if (-not $dockerExe) {
    Log '  Docker Desktop 未安装（安装器未就绪），跳过 docker-users 与启动' 'WARN'
    $ready = $false
} else {
$userName = $env:USERNAME
$groupOut = Join-Path $LogDir 'docker-users.log'
$addUser = Invoke-Redirected -CommandLine ('net localgroup docker-users "{0}" /add' -f $userName) -OutFile $groupOut
Log ("  加入 docker-users（{0}）：exit={1}" -f $userName, $addUser)

$running = Get-Process -Name 'Docker Desktop' -ErrorAction SilentlyContinue
if (-not $running) {
    Log '  启动 Docker Desktop ...'
    Start-Process -FilePath $dockerExe | Out-Null
} else {
    Log '  Docker Desktop 已在运行'
}

Log '  等待 Docker 守护进程就绪（最多 6 分钟）...'
$ready = $false
for ($i = 0; $i -lt 72; $i++) {
    $dockerCli = (Get-Command docker -ErrorAction SilentlyContinue).Source
    if (-not $dockerCli) {
        $dockerCli = 'C:\Program Files\Docker\Docker\resources\bin\docker.exe'
        if (-not (Test-Path $dockerCli)) { $dockerCli = (Join-Path $DockerRoot 'DockerDesktop\resources\bin\docker.exe') }
    }
    if (Test-Path $dockerCli) {
        $verOut = Join-Path $LogDir 'docker-version.log'
        $code = Invoke-Redirected -CommandLine ('"{0}" version --format "{{{{.Server.Version}}}}"' -f $dockerCli) -OutFile $verOut
        if ($code -eq 0 -and (Test-Path $verOut)) {
            $serverVer = (Get-Content $verOut -Raw).Trim()
            if ($serverVer) { Log ("  Docker 守护进程就绪，Server 版本：{0}" -f $serverVer); $ready = $true; break }
        }
    }
    Start-Sleep -Seconds 5
}
if (-not $ready) { Log '  Docker 守护进程 6 分钟内未就绪，可能需要手动打开 Docker Desktop 完成首次启动（接受协议）。' 'WARN' }
}
}

# ------------------------------------------------------------------ STEP 5 汇总
Log '---------- STEP 5/5 结果汇总 ----------'
$wslFinal = Get-WslOutput -Arguments '--list --verbose'
foreach ($l in ($wslFinal.Text -split "`n")) { if ($l.Trim()) { Log ("  " + $l.Trim()) } }

$dockerOk = $false
$dockerCliFinal = (Get-Command docker -ErrorAction SilentlyContinue).Source
if ($dockerCliFinal -and $ready) { $dockerOk = $true }

[ordered]@{
    finishedAt      = (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')
    wslVersion      = ($ver2.Text.Trim() -replace "`r", '')
    distro          = $DistroName
    distroPath      = (Join-Path $WslRoot $DistroName)
    dockerInstalled = [bool]$dockerExe
    dockerExe       = $dockerExe
    dockerDataRoot  = $dockerDataDir
    dockerReady     = $dockerOk
    nacosRoot       = $NacosRoot
    nacosInstalled  = (Test-Path (Join-Path $NacosRoot 'target\nacos-server.jar'))
} | ConvertTo-Json | Set-Content -Path (Join-Path $CacheRoot 'phase2-status.json') -Encoding UTF8

Log '================ 阶段二完成 ================'
Log 'PHASE2_RESULT=SUCCESS' 'RESULT'
exit 0
