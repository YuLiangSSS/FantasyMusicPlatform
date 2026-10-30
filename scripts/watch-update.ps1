# 幻乐 Fantasy Music — 开发期「准实时」同步到服务器
#
# 原理：轮询文件哈希（比 FileSystemWatcher 更可靠，编辑器原子保存也能捕获）
#   - 前端（frontend/src、public、index.html、vite.config.js）变化
#       → npm run build → 只上传 web/ → 服务器替换静态文件（不重启任何服务）
#   - 后端（某个服务的 src）变化（-WithBackend）
#       → mvn package → 只上传该模块 jar → 只重启该服务
#   - fantasy-common* 变化 → 视为全部模块受影响
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File scripts\watch-update.ps1 -Server <IP> -Key <pem>
#   powershell -ExecutionPolicy Bypass -File scripts\watch-update.ps1 -Server <IP> -Key <pem> -WithBackend
#
# 停止：Ctrl + C
# 注意：开发期建议同时开本机 npm run dev 看 HMR；这个脚本只是把结果推到服务器。

param(
    [Parameter(Mandatory = $true)][string]$Server,
    [Parameter(Mandatory = $true)][string]$Key,
    [switch]$WithBackend,
    [int]$IntervalSeconds = 2
)

$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# SSH 公共参数：主机密钥记录放在项目内（不带进版本库），
# 这样机器重装 / 公网 IP 被回收时不会触发吓人的 MITM 警告，也便于定位问题。
$knownHosts = Join-Path $root ".tools\local\ssh\known_hosts"
New-Item -ItemType Directory -Force -Path (Split-Path $knownHosts) | Out-Null
$sshCommon = @('-o', 'StrictHostKeyChecking=accept-new', '-o', "UserKnownHostsFile=$knownHosts", '-o', 'ConnectTimeout=15', '-o', 'BatchMode=yes')

function Write-AuthHint {
    Write-Host "  ! 认证失败。常见原因：" -ForegroundColor Yellow
    Write-Host "    1) 服务器被重装/更换：authorized_keys 里没有这把公钥了" -ForegroundColor DarkGray
    Write-Host "    2) 公网 IP 被回收分给了别人（控制台确认实例与 IP 是否还是你的）" -ForegroundColor DarkGray
    Write-Host "    3) 密钥路径不对：$Key" -ForegroundColor DarkGray
}

if (-not (Test-Path $Key)) { throw "找不到密钥：$Key" }

function Write-Info($msg) { Write-Host ("[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $msg) -ForegroundColor Cyan }
function Write-Ok($msg) { Write-Host ("[{0}] ✓ {1}" -f (Get-Date -Format 'HH:mm:ss'), $msg) -ForegroundColor Green }
function Write-Warn2($msg) { Write-Host ("[{0}] ! {1}" -f (Get-Date -Format 'HH:mm:ss'), $msg) -ForegroundColor Yellow }

function Get-PathHash([string[]]$patterns, [string[]]$excludes = @()) {
    $files = @()
    foreach ($p in $patterns) {
        $files += Get-ChildItem -Path $p -Recurse -File -ErrorAction SilentlyContinue
    }
    $files = $files | Where-Object {
        $f = $_
        -not ($excludes | Where-Object { $f.FullName -match $_ })
    } | Sort-Object FullName -Unique
    if (-not $files) { return "empty" }
    $sb = New-Object System.Text.StringBuilder
    foreach ($f in $files) {
        # 大文件（如 public/audio 里的 27MB 音频）用「大小 + 最后写入时间」代替全文哈希，
        # 否则每 2 秒轮询都要重算几十 MB，白吃 CPU 和磁盘
        if ($f.Length -gt 1MB) {
            $sig = "big:{0}:{1}" -f $f.Length, $f.LastWriteTimeUtc.Ticks
        } else {
            $sig = (Get-FileHash $f.FullName -Algorithm SHA256).Hash
        }
        [void]$sb.Append($f.FullName).Append('|').Append($sig).Append(';')
    }
    $bytes = [System.Text.Encoding]::UTF8.GetBytes($sb.ToString())
    $sha = [System.Security.Cryptography.SHA256]::Create()
    return ([BitConverter]::ToString($sha.ComputeHash($bytes))).Replace('-', '')
}

# 后端模块 → 源码目录
$modules = [ordered]@{
    user    = 'backend\fantasy-user-service\src'
    music   = 'backend\fantasy-music-service\src'
    library = 'backend\fantasy-library-service\src'
    gateway = 'backend\fantasy-gateway\src'
}
$commonDirs = @('backend\fantasy-common\src', 'backend\fantasy-common-web\src')

Write-Info "目标服务器：$Server"
Write-Info "后端监听：$([bool]$WithBackend)  轮询间隔：${IntervalSeconds}s"
Write-Info "开始监听（Ctrl+C 停止）…"

$frontPatterns = @('frontend\src', 'frontend\public', 'frontend\index.html', 'frontend\vite.config.js')
$frontHash = Get-PathHash $frontPatterns

$modHashes = @{}
foreach ($k in $modules.Keys) { $modHashes[$k] = Get-PathHash @($modules[$k]) }
$commonHash = Get-PathHash $commonDirs

$jdk = $null
foreach ($cand in @($env:JAVA_HOME, 'C:\Program Files\Java\jdk-21', 'D:\IntelliJ IDEA Community Edition 2025.2.6.3\jbr')) {
    if (-not $cand) { continue }
    $javac = Join-Path $cand 'bin\javac.exe'
    if (-not (Test-Path $javac)) { continue }
    $v = (& cmd.exe /c "`"$javac`" -version 2>&1" | Out-String).Trim()
    if ($v -match 'javac\s+(\d+)' -and [int]$Matches[1] -ge 21) { $jdk = $cand; break }
}

$mvn = if (Test-Path "$root\.tools\bin\apache-maven-3.9.16\bin\mvn.cmd") {
    "$root\.tools\bin\apache-maven-3.9.16\bin\mvn.cmd"
} else { "mvn" }

function Send-Payload([string[]]$jarNames, [bool]$withWeb, [string]$reason) {
    $stage = Join-Path $root 'dist-deploy\watch'
    if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
    New-Item -ItemType Directory -Force -Path $stage | Out-Null

    if ($jarNames.Count -gt 0) {
        New-Item -ItemType Directory -Force -Path "$stage\jars" | Out-Null
        $jarMap = @{
            user    = 'backend\fantasy-user-service\target\fantasy-user-service.jar'
            music   = 'backend\fantasy-music-service\target\fantasy-music-service.jar'
            library = 'backend\fantasy-library-service\target\fantasy-library-service.jar'
            gateway = 'backend\fantasy-gateway\target\fantasy-gateway.jar'
        }
        foreach ($n in $jarNames) {
            Copy-Item (Join-Path $root $jarMap[$n]) (Join-Path $stage "jars\$n.jar") -Force
        }
    }
    if ($withWeb) {
        New-Item -ItemType Directory -Force -Path "$stage\web" | Out-Null
        Copy-Item "$root\frontend\dist\*" "$stage\web" -Recurse -Force
    }

    $items = @()
    if ($jarNames.Count -gt 0) { $items += 'jars' }
    if ($withWeb) { $items += 'web' }
    if ($items.Count -eq 0) { return }

    $tar = Join-Path $root 'dist-deploy\watch-payload.tar.gz'
    if (Test-Path $tar) { Remove-Item $tar -Force }
    Push-Location $stage
    & tar.exe -czf $tar @items
    Pop-Location

    $t0 = Get-Date
    & scp -i $Key @sshCommon $tar "root@${Server}:/root/fantasy-update.tar.gz"
    if ($LASTEXITCODE -ne 0) { Write-AuthHint; Write-Warn2 "上传失败（详见上方提示）"; return }
    & ssh -i $Key @sshCommon "root@$Server" 'bash /root/update-server.sh /root/fantasy-update.tar.gz' |
        Select-String -Pattern '✓|未变化|变更|接口已恢复|后端无|active' | ForEach-Object { Write-Host "    $($_.Line.Trim())" -ForegroundColor DarkGray }
    $sec = [math]::Round(((Get-Date) - $t0).TotalSeconds, 1)
    Write-Ok "$reason → 已同步（${sec}s）"
}

while ($true) {
    Start-Sleep -Seconds $IntervalSeconds

    # ---------- 前端 ----------
    $newFront = Get-PathHash $frontPatterns
    if ($newFront -ne $frontHash) {
        # 等写入稳定后再取一次；若与已处理版本相同，说明只是编辑器写入抖动，忽略
        Start-Sleep -Seconds $IntervalSeconds
        $stable = Get-PathHash $frontPatterns
        if ($stable -eq $frontHash) { continue }
        $frontHash = $stable

        Write-Info "检测到前端变化，开始构建 …"
        Push-Location "$root\frontend"
        & npm.cmd run build 2>&1 | Select-Object -Last 3 | ForEach-Object { Write-Host "    $_" -ForegroundColor DarkGray }
        $code = $LASTEXITCODE
        Pop-Location
        if ($code -ne 0) { Write-Warn2 "前端构建失败，跳过同步"; continue }

        # 产物去重：构建出来和上次上传的一模一样（例如只改了注释/未影响产物）就不浪费带宽
        $distHash = Get-PathHash @('frontend\dist')
        if ($distHash -eq $lastDistHash) {
            Write-Info "产物与上次一致，跳过上传"
            continue
        }
        $lastDistHash = $distHash
        Send-Payload @() $true '前端更新'
        continue
    }

    if (-not $WithBackend) { continue }

    # ---------- 后端 ----------
    $changedMods = @()
    foreach ($k in $modules.Keys) {
        $h = Get-PathHash @($modules[$k])
        if ($h -ne $modHashes[$k]) { $modHashes[$k] = $h; $changedMods += $k }
    }
    $newCommon = Get-PathHash $commonDirs
    $commonTouched = $newCommon -ne $commonHash
    if ($commonTouched) {
        $commonHash = $newCommon
        $changedMods = @($modules.Keys)   # common 变化影响全部服务
    }
    if ($changedMods.Count -eq 0) { continue }

    if (-not $jdk) { Write-Warn2 "未找到 JDK 21，跳过后端同步"; continue }

    Start-Sleep -Seconds 2
    Write-Info "检测到后端变化：$($changedMods -join ', ')，开始编译 …"
    $env:JAVA_HOME = $jdk
    Push-Location "$root\backend"
    & $mvn -B -DskipTests package 2>&1 | Select-String -Pattern 'BUILD|ERROR' | ForEach-Object { Write-Host "    $($_.Line.Trim())" -ForegroundColor DarkGray }
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) { Write-Warn2 "编译失败，跳过同步"; continue }
    Send-Payload $changedMods $false ("后端更新：" + ($changedMods -join ','))
}
