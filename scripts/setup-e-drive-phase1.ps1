<#
.SYNOPSIS
    阶段一：启用 WSL2 所需的 Windows 功能，并把安装包预下载到 E 盘。

.DESCRIPTION
    必须以管理员身份运行（UAC 提权）。本阶段不会重启电脑。

    设计约束（踩过的坑，改脚本时别回退）：
      1. 不要用 PowerShell 捕获取原生程序（dism.exe / curl.exe）的输出：
         逐行 Add-Content 会非常慢，看起来像挂死。DISM 用 cmd 重定向到文件。
      2. 下载统一用 .NET WebClient，不产生子进程管道，Celeron 上也稳定。
      3. 提权进程必须在「发起命令的进程存活期间」运行，调用方要用 -Wait。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\setup-e-drive-phase1.ps1
#>
param(
    [string]$CacheRoot  = 'E:\_install_cache',
    [string]$WslRoot    = 'E:\WSL',
    [string]$DockerRoot = 'E:\Docker',
    [string]$NacosRoot  = 'E:\nacos',
    [string]$LogDir     = 'C:\Users\Admin\Desktop\MusicPlatform\logs',
    [switch]$SkipDockerDownload,
    [int]$DockerDownloadMinutes = 240
)

$ErrorActionPreference = 'Stop'
$ProgressPreference    = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Path $LogDir -Force | Out-Null }
$script:LogFile = Join-Path $LogDir 'setup-e-drive-phase1.log'

function Log {
    param([string]$Message, [string]$Level = 'INFO')
    $line = '[{0}][{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    Write-Host $line
    Add-Content -Path $script:LogFile -Value $line -Encoding UTF8
}

function Fail {
    param([string]$Message)
    Log $Message 'FAIL'
    Log 'PHASE1_RESULT=FAILED' 'RESULT'
    exit 1
}

function Invoke-FileDownload {
    param(
        [Parameter(Mandatory = $true)][string]$Url,
        [Parameter(Mandatory = $true)][string]$Destination,
        [long]$MinBytes = 1MB,
        [int]$Rounds = 3
    )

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
            Log ("  文件过小：{0} 字节" -f (Get-Item $part).Length) 'WARN'
        } catch {
            Log ("  下载失败：{0}" -f $_.Exception.Message) 'WARN'
        } finally {
            if ($client) { try { $client.Dispose() } catch { } }
        }
        Start-Sleep -Seconds 5
    }
    return $false
}

function Test-FileHashMatch {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)][string]$Expected,
        [string]$Algorithm = 'SHA256'
    )
    $actual = (Get-FileHash -Path $Path -Algorithm $Algorithm).Hash.ToLower()
    if ($actual -ne $Expected.ToLower()) {
        Log ("  校验失败：{0} 期望 {1} 实际 {2}" -f (Split-Path $Path -Leaf), $Expected, $actual) 'FAIL'
        return $false
    }
    Log ("  校验通过（{0}）：{1}" -f $Algorithm, (Split-Path $Path -Leaf))
    return $true
}

# ------------------------------------------------------------------ 开始
Log '================ 阶段一开始 ================'
Log ("PowerShell：{0}　用户：{1}" -f $PSVersionTable.PSVersion, (whoami))

$principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Fail '当前进程不是管理员，请以管理员身份运行。'
}
Log '管理员权限：OK'

if (-not (Test-Path 'E:\')) { Fail '未找到 E 盘' }
$freeGb = [math]::Round((Get-PSDrive -Name E).Free / 1GB, 1)
Log ("E 盘可用空间：{0} GB" -f $freeGb)
if ($freeGb -lt 20) { Fail ("E 盘空间不足 20 GB（当前 {0} GB）" -f $freeGb) }

try {
    $cpu = Get-CimInstance Win32_Processor -ErrorAction Stop | Select-Object -First 1
    Log ("CPU：{0}　BIOS 虚拟化：{1}" -f $cpu.Name, $cpu.VirtualizationFirmwareEnabled)
    if ($cpu.VirtualizationFirmwareEnabled -eq $false) {
        Log 'BIOS 未开启 CPU 虚拟化，WSL2/Docker 无法运行，需进 BIOS 打开 VT-x。' 'WARN'
    }
} catch {
    Log ("读取 CPU 信息失败：{0}" -f $_.Exception.Message) 'WARN'
}

# ------------------------------------------------------------------ STEP 1 功能
Log '---------- STEP 1/4 启用 WSL2 相关 Windows 功能 ----------'
$dismLog = Join-Path $LogDir 'dism-enable.log'
foreach ($feature in @('Microsoft-Windows-Subsystem-Linux', 'VirtualMachinePlatform')) {
    $state = 'Unknown'
    try { $state = (Get-WindowsOptionalFeature -Online -FeatureName $feature -ErrorAction Stop).State } catch { }

    if ($state -eq 'Enabled') {
        Log ("  {0}：已启用，跳过" -f $feature)
        continue
    }

    Log ("  {0}：当前 {1}，开始启用（DISM 通常需要 1-3 分钟）..." -f $feature, $state)
    $cmdLine = 'dism.exe /online /enable-feature /featurename:{0} /all /norestart >> "{1}" 2>&1' -f $feature, $dismLog
    & cmd.exe /c $cmdLine
    $code = $LASTEXITCODE

    $nowState = 'Unknown'
    try { $nowState = (Get-WindowsOptionalFeature -Online -FeatureName $feature -ErrorAction Stop).State } catch { }
    Log ("  {0}：dism exit={1}，当前状态={2}" -f $feature, $code, $nowState)

    # 0 = 成功，3010 = 成功但需要重启
    if ($code -ne 0 -and $code -ne 3010) {
        Fail ("启用 {0} 失败（exit={1}），详见 {2}" -f $feature, $code, $dismLog)
    }
}

# ------------------------------------------------------------------ STEP 2 目录
Log '---------- STEP 2/4 创建 E 盘目标目录 ----------'
foreach ($dir in @($CacheRoot, $WslRoot, $DockerRoot)) {
    if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
    Log ("  就绪：{0}" -f $dir)
}

# ------------------------------------------------------------------ STEP 3 下载
Log '---------- STEP 3/4 下载安装包到 E 盘缓存 ----------'

$ubuntuUrl  = 'https://cloud-images.ubuntu.com/wsl/releases/24.04/current/ubuntu-noble-wsl-amd64-24.04lts.rootfs.tar.gz'
$ubuntuFile = Join-Path $CacheRoot 'ubuntu-noble-wsl-amd64-24.04lts.rootfs.tar.gz'
$ubuntuSums = Join-Path $CacheRoot 'ubuntuwsl-SHA256SUMS'

if ((Test-Path $ubuntuFile) -and ((Get-Item $ubuntuFile).Length -gt 300MB)) {
    Log '  Ubuntu 24.04 rootfs：已存在，跳过下载'
} elseif (-not (Invoke-FileDownload -Url $ubuntuUrl -Destination $ubuntuFile -MinBytes 300MB)) {
    Fail 'Ubuntu 24.04 rootfs 下载失败'
}

if (Invoke-FileDownload -Url 'https://cloud-images.ubuntu.com/wsl/releases/24.04/current/SHA256SUMS' -Destination $ubuntuSums -MinBytes 100) {
    $line = Get-Content $ubuntuSums | Where-Object { $_ -match 'ubuntu-noble-wsl-amd64-24\.04lts\.rootfs\.tar\.gz' } | Select-Object -First 1
    if ($line) {
        if (-not (Test-FileHashMatch -Path $ubuntuFile -Expected (($line -split '\s+')[0]))) {
            Fail 'Ubuntu rootfs SHA256 校验失败'
        }
    } else {
        Log '  SHA256SUMS 中无对应条目，跳过校验' 'WARN'
    }
} else {
    Log '  SHA256SUMS 下载失败，跳过校验' 'WARN'
}

$dockerUrl  = 'https://desktop.docker.com/win/main/amd64/235549/Docker%20Desktop%20Installer.exe'
$dockerFile = Join-Path $CacheRoot 'DockerDesktopInstaller.exe'
$dockerSha  = '5417CEDC1AEB16B488B8084025246B64A5E9DA4D71388F324B107140DFE00699'
$dlScript   = Join-Path $PSScriptRoot 'download-resumable.ps1'
$mptScript   = Join-Path $PSScriptRoot 'download-multipart.ps1'

if ($SkipDockerDownload) {
    # Docker CDN 限速时用 scripts\download-docker-desktop.ps1 单独做断点续传
    Log '  按参数要求跳过 Docker Desktop 安装器下载' 'WARN'
} else {
    & $mptScript -Url $dockerUrl -Destination $dockerFile -Sha256 $dockerSha -LogDir $LogDir -MaxMinutes $DockerDownloadMinutes -Parts 16
    if ($LASTEXITCODE -ne 0) { Fail 'Docker Desktop 安装器下载失败（可稍后重跑本脚本续传）' }
}

$nacosUrl  = 'https://download.nacos.io/nacos-server/nacos-server-2.5.5.zip'
$nacosFile = Join-Path $CacheRoot 'nacos-server-2.5.5.zip'
$nacosMd5  = '597cce0276ec20977bf3e970843f9b48'

if ((Test-Path $nacosFile) -and ((Get-Item $nacosFile).Length -gt 100MB)) {
    Log '  Nacos 2.5.5：已存在，跳过下载'
} else {
    & $mptScript -Url $nacosUrl -Destination $nacosFile -Md5 $nacosMd5 -LogDir $LogDir -MaxMinutes 40 -Parts 16
    if ($LASTEXITCODE -ne 0) { Fail 'Nacos 安装包下载失败（可稍后重跑本脚本续传）' }
}

# ------------------------------------------------------------------ STEP 4 Nacos
Log '---------- STEP 4/4 解压并配置 Nacos ----------'
if (Test-Path (Join-Path $NacosRoot 'target\nacos-server.jar')) {
    Log ("  Nacos 已存在于 {0}，跳过解压" -f $NacosRoot)
} else {
    $extractTmp = Join-Path $CacheRoot 'nacos-extract'
    if (Test-Path $extractTmp) { Remove-Item $extractTmp -Recurse -Force }
    New-Item -ItemType Directory -Path $extractTmp -Force | Out-Null
    Log '  解压中（约 1-2 分钟）...'
    Expand-Archive -Path $nacosFile -DestinationPath $extractTmp -Force
    $inner = Join-Path $extractTmp 'nacos'
    if (-not (Test-Path $inner)) { Fail ("解压目录里没有 nacos 文件夹：{0}" -f $extractTmp) }
    if (Test-Path $NacosRoot) { Remove-Item $NacosRoot -Recurse -Force }
    Move-Item -Path $inner -Destination $NacosRoot
    Remove-Item $extractTmp -Recurse -Force
    Log ("  已解压到：{0}" -f $NacosRoot)
}

$startNacos = @'
# 启动 Nacos 2.5.5（standalone，8848，数据落在 E:\nacos\data）
$ErrorActionPreference = 'Stop'
$NacosHome = 'E:\nacos'

$candidates = @()
if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
$candidates += @('C:\Program Files\Java\jdk1.8.0_102', 'C:\Program Files\Java\jdk-17', 'C:\Program Files\Java\jdk-21')
$candidates += (Get-ChildItem 'C:\Program Files\Java' -Directory -ErrorAction SilentlyContinue | ForEach-Object { $_.FullName })

$javaHome = $null
foreach ($candidate in $candidates) {
    if ($candidate -and (Test-Path (Join-Path $candidate 'bin\java.exe'))) { $javaHome = $candidate; break }
}
if (-not $javaHome) { throw '未找到 JDK，请设置 JAVA_HOME 后重试' }

$env:JAVA_HOME = $javaHome
Write-Host (">> 使用 JDK：{0}" -f $javaHome) -ForegroundColor Cyan
Set-Location (Join-Path $NacosHome 'bin')
cmd.exe /c 'startup.cmd -m standalone'
Write-Host '>> Nacos 启动中，控制台：http://127.0.0.1:8848/nacos （默认 nacos/nacos）' -ForegroundColor Green
'@

$stopNacos = @'
# 停止本机原生 Nacos（关闭监听 8848 的 java 进程）
$conn = Get-NetTCPConnection -LocalPort 8848 -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $conn) { Write-Host '未发现监听 8848 的进程' -ForegroundColor Yellow; return }
$proc = Get-Process -Id $conn.OwningProcess -ErrorAction SilentlyContinue
if ($proc) {
    Stop-Process -Id $proc.Id -Force
    Write-Host (">> 已停止 Nacos 进程 PID {0}" -f $proc.Id) -ForegroundColor Green
}
'@

$utf8Bom = New-Object System.Text.UTF8Encoding($true)
[IO.File]::WriteAllText((Join-Path $NacosRoot 'start-nacos.ps1'), $startNacos, $utf8Bom)
[IO.File]::WriteAllText((Join-Path $NacosRoot 'stop-nacos.ps1'), $stopNacos, $utf8Bom)
Log '  已生成 E:\nacos\start-nacos.ps1 / stop-nacos.ps1'

[ordered]@{
    generatedAt = (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')
    ubuntu      = $ubuntuUrl
    docker      = $dockerUrl
    nacos       = $nacosUrl
    cacheRoot   = $CacheRoot
    wslRoot     = $WslRoot
    dockerRoot  = $DockerRoot
    nacosRoot   = $NacosRoot
} | ConvertTo-Json | Set-Content -Path (Join-Path $CacheRoot 'phase1-info.json') -Encoding UTF8

Log '================ 阶段一完成 ================'
Log '下一步：重启电脑，然后执行 scripts\setup-e-drive-phase2.ps1'
Log 'PHASE1_RESULT=SUCCESS' 'RESULT'
exit 0
