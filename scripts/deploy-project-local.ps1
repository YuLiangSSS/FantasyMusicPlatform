<#
.SYNOPSIS
    幻乐（MusicPlatform）本地部署一键脚本。

.DESCRIPTION
    把「让项目跑起来」所需的本地环境全部装好：
      1. JDK 21 下载并解压到 E:\Java\jdk-21（项目 pom 是 release 21）
      2. 设置机器级 JAVA_HOME / MAVEN_HOME / PATH
      3. 创建并启动 fantasy-mysql(3307) / fantasy-redis(6380) 容器
      4. mvn 编译打包后端四个服务
      5. 重建数据库 + 导入曲库 + 写入演示账号（scripts\reset-db.ps1 -Mode Full）
      6. 前端 npm install（npm 走 npmmirror 镜像）

    必须以管理员身份运行（要写机器级环境变量、跑 docker、注册计划任务）。
    幂等：已完成的步骤会跳过，成功后写标记 E:\_install_cache\.project-deploy.done。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\deploy-project-local.ps1
#>
param(
    [string]$ProjectRoot = 'C:\Users\Admin\Desktop\MusicPlatform',
    [string]$JdkDir      = 'E:\Java\jdk-21',
    [string]$CacheRoot   = 'E:\_install_cache',
    [string]$LogDir      = 'C:\Users\Admin\Desktop\MusicPlatform\logs',
    [switch]$Force,
    [switch]$SkipFrontend
)

$ErrorActionPreference = 'Stop'
$ProgressPreference    = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

if (-not (Test-Path $LogDir))    { New-Item -ItemType Directory -Path $LogDir -Force | Out-Null }
if (-not (Test-Path $CacheRoot)) { New-Item -ItemType Directory -Path $CacheRoot -Force | Out-Null }

$logFile = Join-Path $LogDir 'deploy-project.log'
$marker  = Join-Path $CacheRoot '.project-deploy.done'

function Log {
    param([string]$Message, [string]$Level = 'INFO')
    $line = '[{0}][{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    Write-Host $line
    Add-Content -Path $logFile -Value $line -Encoding UTF8
}

function Fail {
    param([string]$Message)
    Log $Message 'FAIL'
    Log 'DEPLOY_RESULT=FAILED' 'RESULT'
    exit 1
}

# 兜底：任何终止性错误都要写进日志（踩过「PowerShell 把原生程序 stderr 当终止错误」导致静默退出的坑）
trap {
    Log ("脚本异常终止：{0}" -f $_.Exception.Message) 'FAIL'
    try { Log ("位置：{0}" -f $_.InvocationInfo.PositionMessage) 'FAIL' } catch { }
    Log 'DEPLOY_RESULT=FAILED' 'RESULT'
    exit 1
}

# 原生命令（java -version / mvn / npm）会往 stderr 写内容，Stop 模式下会被当终止错误，统一用这个包一层
function Invoke-NativeCapture {
    param([string]$Exe, [string[]]$Arguments = @())
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { $out = (& $Exe @Arguments 2>&1 | Out-String).Trim() } catch { $out = '' } finally { $ErrorActionPreference = $prev }
    return $out
}

# 原生程序统一用 cmd 重定向（PowerShell 逐行捕获取会很慢）
function Invoke-Redirected {
    param([string]$CommandLine, [string]$OutFile)
    & cmd.exe /c ('{0} >> "{1}" 2>&1' -f $CommandLine, $OutFile)
    return $LASTEXITCODE
}

# 国内可用的 Docker Hub 镜像站（按优先级尝试）
$script:DockerMirrors = @(
    'docker.m.daocloud.io',
    'docker.1ms.run',
    'hub.rat.dev',
    'dockerproxy.cn',
    'docker.xuanyuan.me',
    'dockerpull.org'
)

function Get-ReachableDockerMirrors {
    $ok = @()
    foreach ($m in $script:DockerMirrors) {
        $prev = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        try { $code = (& curl.exe -s -o NUL -w '%{http_code}' --max-time 8 ("https://{0}/v2/" -f $m) 2>$null) } catch { $code = '000' } finally { $ErrorActionPreference = $prev }
        if ("$code" -match '^(200|401)$') { Log ("  镜像站可用：{0}（HTTP {1}）" -f $m, $code); $ok += $m }
        else { Log ("  镜像站不可用：{0}（{1}）" -f $m, $code) }
    }
    return $ok
}

# 确保镜像可用：先试本地 → Docker Hub 直连 → 逐个镜像站（拉下来后打回标准 tag）
function Ensure-DockerImage {
    param([string]$Image, [string]$DockerExe, [string[]]$Mirrors = @(), [string]$LogBase)

    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    & cmd.exe /c ('"{0}" image inspect {1} >nul 2>nul' -f $DockerExe, $Image)
    $exists = ($LASTEXITCODE -eq 0)
    $ErrorActionPreference = $prev
    if ($exists) { Log ("  镜像已存在：{0}" -f $Image); return $true }

    $safeName = $Image -replace '[:/]', '_'
    $pullLog = Join-Path $LogDir ("docker-pull-{0}.log" -f $safeName)

    Log ("  拉取 {0}（Docker Hub 直连）..." -f $Image)
    $code = Invoke-Redirected -CommandLine ('"{0}" pull {1}' -f $DockerExe, $Image) -OutFile $pullLog
    if ($code -eq 0) { Log ("  拉取成功：{0}" -f $Image); return $true }

    foreach ($m in $Mirrors) {
        $remote = '{0}/{1}' -f $m, $Image
        Log ("  直连失败，改用镜像站：{0}" -f $remote) 'WARN'
        $code = Invoke-Redirected -CommandLine ('"{0}" pull {1}' -f $DockerExe, $remote) -OutFile $pullLog
        if ($code -eq 0) {
            $tagCode = Invoke-Redirected -CommandLine ('"{0}" tag {1} {2}' -f $DockerExe, $remote, $Image) -OutFile (Join-Path $LogDir 'docker-tag.log')
            if ($tagCode -eq 0) {
                Log ("  已从镜像站拉取并打标签：{0}" -f $Image)
                return $true
            }
        }
    }
    return $false
}

function Resolve-Exe {
    param([string[]]$Candidates, [string]$FriendlyName)
    foreach ($c in $Candidates) {
        if ($c -and (Test-Path $c)) { return $c }
    }
    $cmd = Get-Command $FriendlyName -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    return $null
}

function Get-JavaMajor {
    param([string]$JavaExe)
    if (-not $JavaExe -or -not (Test-Path $JavaExe)) { return 0 }
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { $out = (& $JavaExe -version 2>&1 | Out-String) } catch { $out = '' } finally { $ErrorActionPreference = $prev }
    if ($out -match 'version "(\d+)(?:\.(\d+))?') {
        $major = [int]$Matches[1]
        if ($major -eq 1 -and $Matches[2]) { $major = [int]$Matches[2] }
        return $major
    }
    return 0
}

# ------------------------------------------------------------------ 0. 前置
Log '================ 项目本地部署开始 ================'
Log ("用户：{0}" -f (whoami))

$isAdmin = (New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $isAdmin) { Fail '需要管理员权限，请以管理员身份运行。' }

if ((Test-Path $marker) -and -not $Force) {
    Log '检测到已部署完成标记，跳过（要重跑请加 -Force）'
    Log 'DEPLOY_RESULT=SUCCESS' 'RESULT'
    exit 0
}

if (-not (Test-Path $ProjectRoot)) { Fail ("项目目录不存在：{0}" -f $ProjectRoot) }

# ------------------------------------------------------------------ 1. JDK 21
Log '---------- STEP 1/6 JDK 21 ----------'
$jdkExe = Join-Path $JdkDir 'bin\java.exe'
if (Test-Path $jdkExe) {
    $existingMajor = Get-JavaMajor -JavaExe $jdkExe
    Log ("已有 {0}，主版本 {1}" -f $JdkDir, $existingMajor)
} else {
    $existingMajor = 0
}

if ($existingMajor -lt 21) {
    $jdkZip = Join-Path $CacheRoot 'OpenJDK21U-jdk_x64_windows_hotspot_21.0.13_9.zip'
    if (-not (Test-Path $jdkZip)) {
        Log '下载 OpenJDK 21（清华镜像，约 196 MB）...'
        $dl = Join-Path $ProjectRoot 'scripts\download-multipart.ps1'
        & $dl -Url 'https://mirrors.tuna.tsinghua.edu.cn/Adoptium/21/jdk/x64/windows/OpenJDK21U-jdk_x64_windows_hotspot_21.0.13_9.zip' `
            -Destination $jdkZip -LogDir $LogDir -MaxMinutes 20 -Parts 16
        if ($LASTEXITCODE -ne 0 -or -not (Test-Path $jdkZip)) { Fail 'JDK 21 下载失败' }
    } else {
        Log 'JDK 21 安装包已存在，跳过下载'
    }

    $jdkTmp = Join-Path $CacheRoot 'jdk21-extract'
    if (Test-Path $jdkTmp) { Remove-Item $jdkTmp -Recurse -Force }
    Log '解压 JDK 21 ...'
    Expand-Archive -Path $jdkZip -DestinationPath $jdkTmp -Force
    $inner = Get-ChildItem $jdkTmp -Directory | Select-Object -First 1
    if (-not $inner) { Fail '解压结果为空' }
    if (Test-Path $JdkDir) { Remove-Item $JdkDir -Recurse -Force }
    New-Item -ItemType Directory -Path (Split-Path $JdkDir -Parent) -Force | Out-Null
    Move-Item -Path $inner.FullName -Destination $JdkDir
    Remove-Item $jdkTmp -Recurse -Force -ErrorAction SilentlyContinue

    $existingMajor = Get-JavaMajor -JavaExe $jdkExe
    Log ("JDK 21 就位：{0}（主版本 {1}）" -f $JdkDir, $existingMajor)
    if ($existingMajor -lt 21) { Fail 'JDK 解压后版本仍不是 21' }
}

# ------------------------------------------------------------------ 2. 环境变量
Log '---------- STEP 2/6 环境变量 ----------'
$mavenDir = 'E:\apache-maven-3.6.3'
if (-not (Test-Path (Join-Path $mavenDir 'bin\mvn.cmd'))) { Fail ("Maven 不存在：{0}" -f $mavenDir) }

[Environment]::SetEnvironmentVariable('JAVA_HOME', $JdkDir, 'Machine')
[Environment]::SetEnvironmentVariable('MAVEN_HOME', $mavenDir, 'Machine')
Log ("JAVA_HOME  -> {0}" -f $JdkDir)
Log ("MAVEN_HOME -> {0}" -f $mavenDir)

$machinePath = [Environment]::GetEnvironmentVariable('Path', 'Machine')
$wantParts = @((Join-Path $JdkDir 'bin'), (Join-Path $mavenDir 'bin'))
$parts = @($machinePath -split ';' | Where-Object { $_ })
foreach ($w in $wantParts) {
    if (-not ($parts | Where-Object { $_.TrimEnd('\') -ieq $w.TrimEnd('\') })) {
        $parts = @($w) + $parts
        Log ("PATH 追加：{0}" -f $w)
    }
}
[Environment]::SetEnvironmentVariable('Path', ($parts -join ';'), 'Machine')

# 当前进程也生效（后面的 mvn / java 直接可用）
$env:JAVA_HOME  = $JdkDir
$env:MAVEN_HOME = $mavenDir
$env:Path = (@((Join-Path $JdkDir 'bin'), (Join-Path $mavenDir 'bin')) + @($env:Path -split ';' | Where-Object { $_ })) -join ';'

Log ("java -version：{0}" -f ((Invoke-NativeCapture -Exe $jdkExe -Arguments @("-version")) -replace "`r?`n", ' | '))

# ------------------------------------------------------------------ 3. Docker 容器
Log '---------- STEP 3/6 MySQL / Redis 容器 ----------'
$dockerExe = Resolve-Exe -Candidates @(
    'E:\Docker\DockerDesktop\resources\bin\docker.exe',
    'C:\Program Files\Docker\Docker\resources\bin\docker.exe'
) -FriendlyName 'docker'
if (-not $dockerExe) { Fail '未找到 docker.exe' }

# 让后续脚本（reset-db / start-dev / start-backend）能用 docker 命令
$dockerBin = Split-Path $dockerExe -Parent
if (($env:Path -split ';') -notcontains $dockerBin) { $env:Path = "$dockerBin;$env:Path" }
Log ("docker: {0}" -f $dockerExe)

# docker 依赖守护进程，给它一点启动时间
$daemonOk = $false
for ($i = 0; $i -lt 30; $i++) {
    & cmd.exe /c ('"{0}" info >nul 2>nul' -f $dockerExe)
    if ($LASTEXITCODE -eq 0) { $daemonOk = $true; break }
    Log '  等待 Docker 守护进程 ...'
    Start-Sleep -Seconds 5
}
if (-not $daemonOk) { Fail 'Docker 守护进程未就绪，请先启动 Docker Desktop' }

# 镜像准备：Docker Hub 在国内直连不通，先探测可用的国内镜像站
Log '  探测 Docker 镜像站 ...'
$mirrors = Get-ReachableDockerMirrors

if (-not (Ensure-DockerImage -Image 'mysql:8.0' -DockerExe $dockerExe -Mirrors $mirrors -LogBase 'mysql')) {
    Fail '无法获取 mysql:8.0 镜像（直连与镜像站都失败，请检查网络或 Docker 镜像加速配置）'
}
if (-not (Ensure-DockerImage -Image 'redis:latest' -DockerExe $dockerExe -Mirrors $mirrors -LogBase 'redis')) {
    Fail '无法获取 redis:latest 镜像'
}

function Test-ContainerExists([string]$name) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $names = & cmd.exe /c ('"{0}" ps -a --format "{{{{.Names}}}}"' -f $dockerExe) 2>&1
    $ErrorActionPreference = $prev
    return (($names | ForEach-Object { "$_".Trim() }) -contains $name)
}

if (Test-ContainerExists 'fantasy-mysql') {
    Log '  fantasy-mysql 已存在，直接启动'
    & cmd.exe /c ('"{0}" start fantasy-mysql >nul 2>nul' -f $dockerExe)
} else {
    Log '  创建 fantasy-mysql（3307，root 密码 Fantasy@2026）...'
    $code = Invoke-Redirected -CommandLine ('"{0}" run -d --name fantasy-mysql -e MYSQL_ROOT_PASSWORD=Fantasy@2026 -e MYSQL_DATABASE=fantasy_music -p 3307:3306 -v fantasy_mysql_data:/var/lib/mysql mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci' -f $dockerExe) -OutFile (Join-Path $LogDir 'docker-mysql.log')
    if ($code -ne 0) { Fail ("创建 fantasy-mysql 失败（exit={0}）" -f $code) }
}

if (Test-ContainerExists 'fantasy-redis') {
    Log '  fantasy-redis 已存在，直接启动'
    & cmd.exe /c ('"{0}" start fantasy-redis >nul 2>nul' -f $dockerExe)
} else {
    Log '  创建 fantasy-redis（6380，AOF）...'
    $code = Invoke-Redirected -CommandLine ('"{0}" run -d --name fantasy-redis -p 6380:6379 -v fantasy_redis_data:/data redis:latest --appendonly yes' -f $dockerExe) -OutFile (Join-Path $LogDir 'docker-redis.log')
    if ($code -ne 0) { Fail ("创建 fantasy-redis 失败（exit={0}）" -f $code) }
}

Log '  等待 MySQL 就绪（首次启动要建库，最多 2 分钟）...'
$mysqlReady = $false
for ($i = 0; $i -lt 60; $i++) {
    & cmd.exe /c ('"{0}" exec fantasy-mysql mysqladmin ping -uroot -pFantasy@2026 --silent >nul 2>nul' -f $dockerExe)
    if ($LASTEXITCODE -eq 0) { $mysqlReady = $true; break }
    Start-Sleep -Seconds 2
}
if (-not $mysqlReady) { Fail 'MySQL 未就绪，请查看 docker logs fantasy-mysql' }
Log '  MySQL 就绪'

# ------------------------------------------------------------------ 4. 后端构建
Log '---------- STEP 4/6 后端构建（mvn package）----------'
$backend = Join-Path $ProjectRoot 'backend'
$mvnExe  = Join-Path $mavenDir 'bin\mvn.cmd'
$buildLog = Join-Path $LogDir 'backend-build.log'

if (Test-Path $buildLog) { Remove-Item $buildLog -Force -ErrorAction SilentlyContinue }
Push-Location $backend
try {
    Log ("  执行：{0} -B -DskipTests package" -f $mvnExe)
    $code = Invoke-Redirected -CommandLine ('"{0}" -B -DskipTests package' -f $mvnExe) -OutFile $buildLog
} finally {
    Pop-Location
}
Log ("  mvn exit={0}" -f $code)

$jars = Get-ChildItem $backend -Recurse -Filter '*.jar' -ErrorAction SilentlyContinue |
        Where-Object { $_.FullName -match '\\target\\' -and $_.Name -notmatch 'sources|javadoc' }
Log ("  产出 jar：{0} 个" -f @($jars).Count)
foreach ($j in $jars) { Log ("    {0}（{1} MB）" -f $j.Name, [math]::Round($j.Length / 1MB, 1)) }

if ($code -ne 0) {
    Log '  构建失败，最后 40 行日志：' 'FAIL'
    if (Test-Path $buildLog) {
        $tail = Get-Content $buildLog -Tail 40
        foreach ($l in $tail) { Log ("    " + $l) }
    }
    Fail '后端构建失败'
}

$gatewayJar = Join-Path $backend 'fantasy-gateway\target\fantasy-gateway.jar'
if (-not (Test-Path $gatewayJar)) { Fail ("未生成 {0}" -f $gatewayJar) }

# ------------------------------------------------------------------ 5. 数据库 / Redis
Log '---------- STEP 5/7 重建数据库 + 清空 Redis ----------'
$mysqlPass = 'Fantasy@2026'
$dbName    = 'fantasy_music'

$code = Invoke-Redirected -CommandLine ('"{0}" exec fantasy-mysql mysql -uroot -p{1} -e "DROP DATABASE IF EXISTS {2}; CREATE DATABASE {2} CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"' -f $dockerExe, $mysqlPass, $dbName) -OutFile (Join-Path $LogDir 'db-reset.log')
Log ("  重建 {0}：exit={1}" -f $dbName, $code)
if ($code -ne 0) { Fail '重建数据库失败，请查看 logs\db-reset.log' }

$code = Invoke-Redirected -CommandLine ('"{0}" exec fantasy-redis redis-cli FLUSHDB' -f $dockerExe) -OutFile (Join-Path $LogDir 'redis-flush.log')
Log ("  清空 Redis：exit={0}" -f $code)

# 直接用端口号停旧进程（stop-backend.ps1 在 PID 失效时会抛错，不能依赖）
foreach ($port in @(8081, 8082, 8083, 8080)) {
    $conn = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($conn) {
        Log ("  停止占用 {0} 的旧进程 PID {1}" -f $port, $conn.OwningProcess)
        Stop-Process -Id $conn.OwningProcess -Force -ErrorAction SilentlyContinue
    }
}
Get-ChildItem -Path $LogDir -Filter '*.pid' -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
Start-Sleep -Seconds 3

# ------------------------------------------------------------------ 5.1 启动后端
Log '---------- STEP 5.1/7 启动四个服务（dev 模式，不依赖 Nacos）----------'
$startDev = Join-Path $ProjectRoot 'scripts\start-dev.ps1'
if (-not (Test-Path $startDev)) { Fail ("找不到 {0}" -f $startDev) }
& $startDev -Services user,music,library,gateway
Log ("  start-dev exit={0}" -f $LASTEXITCODE)
# ------------------------------------------------------------------ 5.2 等待服务 + 曲库
Log '---------- STEP 5.2/7 等待服务就绪 + 曲库导入 Redis ----------'
$allUp = $false
for ($i = 0; $i -lt 90; $i++) {
    $upCount = 0
    foreach ($svc in $svcDefs) {
        try {
            $h = Invoke-RestMethod -Uri ("http://127.0.0.1:{0}/actuator/health" -f $svc.Port) -TimeoutSec 2
            if ($h.status -eq 'UP') { $upCount++ }
        } catch { }
    }
    if ($upCount -eq 4) { $allUp = $true; break }
    Start-Sleep -Seconds 2
}
Log ("  四个服务就绪：{0}" -f $allUp)

$catalogOk = $false
for ($i = 0; $i -lt 60; $i++) {
    try {
        $song = Invoke-RestMethod -Uri 'http://127.0.0.1:8082/api/music/songs/1' -TimeoutSec 3
        if ($song.code -eq 200) { $catalogOk = $true; break }
    } catch { }
    Start-Sleep -Seconds 2
}
if ($catalogOk) { Log '  曲库已导入 Redis（/api/music/songs/1 = 200）' } else { Log '  曲库仍未就绪，种子可能失败' 'WARN' }

# ------------------------------------------------------------------ 5.3 演示数据
Log '---------- STEP 5.3/7 写入演示账号 / 歌单 / 论坛数据 ----------'
$pythonExe = (Get-Command python -ErrorAction SilentlyContinue).Source
if (-not $pythonExe) { $pythonExe = (Get-Command py -ErrorAction SilentlyContinue).Source }
if (-not $pythonExe) { Fail '未找到 Python，无法写入演示数据' }

foreach ($seed in @('seed_demo_data.py', 'seed_vip_accounts.py')) {
    $seedPath = Join-Path $ProjectRoot ('scripts\' + $seed)
    $seedLog  = Join-Path $LogDir ('seed-' + ($seed -replace '\.py$', '') + '.log')
    Log ("  执行 {0} ..." -f $seed)
    $code = Invoke-Redirected -CommandLine ('"{0}" "{1}"' -f $pythonExe, $seedPath) -OutFile $seedLog
    Log ("  {0} exit={1}" -f $seed, $code)
    if ($code -ne 0) {
        Log ("  {0} 失败，最后 20 行：" -f $seed) 'WARN'
        if (Test-Path $seedLog) { foreach ($l in (Get-Content $seedLog -Tail 20)) { Log ('    ' + $l) } }
    }
}

# ------------------------------------------------------------------ 6. 前端依赖
Log '---------- STEP 6/7 前端依赖 ----------'
if ($SkipFrontend) {
    Log '  按参数跳过前端 npm install'
} else {
    $frontend = Join-Path $ProjectRoot 'frontend'
    if (Test-Path (Join-Path $frontend 'node_modules')) {
        Log '  node_modules 已存在，跳过 npm install'
    } else {
        $npmConfig = Join-Path $frontend '.npmrc'
        if (-not (Test-Path $npmConfig)) {
            Set-Content -Path $npmConfig -Value 'registry=https://registry.npmmirror.com' -Encoding ASCII
            Log '  已设置前端 .npmrc 使用 npmmirror 镜像'
        }
        $npmLog = Join-Path $LogDir 'frontend-npm-install.log'
        Log '  npm install（约 1-3 分钟）...'
        Push-Location $frontend
        try { $npmCode = Invoke-Redirected -CommandLine 'npm.cmd install' -OutFile $npmLog } finally { Pop-Location }
        Log ("  npm exit={0}" -f $npmCode)
        if ($npmCode -ne 0) {
            Log '  npm install 失败，最后 30 行：' 'FAIL'
            if (Test-Path $npmLog) { foreach ($l in (Get-Content $npmLog -Tail 30)) { Log ('    ' + $l) } }
        }
    }
}

# ------------------------------------------------------------------ 7. 验证
Log '---------- STEP 7/7 验证 ----------'
$okCount = 0
foreach ($svc in @(@{n='user-service';p=8081}, @{n='music-service';p=8082}, @{n='library-service';p=8083}, @{n='gateway';p=8080})) {
    $up = $false
    for ($i = 0; $i -lt 10; $i++) {
        try {
            $h = Invoke-RestMethod -Uri ("http://127.0.0.1:{0}/actuator/health" -f $svc.p) -TimeoutSec 2
            if ($h.status -eq 'UP') { $up = $true; break }
        } catch { }
        Start-Sleep -Seconds 2
    }
    if ($up) { $okCount++; Log ("  [UP]   {0} :{1}" -f $svc.n, $svc.p) } else { Log ("  [DOWN] {0} :{1}" -f $svc.n, $svc.p) 'WARN' }
}

$loginOk = $false
try {
    $body = @{ account = 'fantasy'; password = 'fantasy123' } | ConvertTo-Json
    $login = Invoke-RestMethod -Uri 'http://127.0.0.1:8080/api/auth/login' -Method Post -Body $body -ContentType 'application/json' -TimeoutSec 10
    if ($login.code -eq 200) { $loginOk = $true; Log '  [OK]   登录接口验证通过（fantasy/fantasy123）' }
    else { Log ("  [WARN] 登录返回：{0}" -f ($login | ConvertTo-Json -Compress)) 'WARN' }
} catch {
    Log ("  登录验证失败：{0}" -f $_.Exception.Message) 'WARN'
}

[ordered]@{
    finishedAt      = (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')
    javaHome        = $JdkDir
    mavenHome       = $mavenDir
    docker          = $dockerExe
    jars            = @($jars).Count
    servicesUp      = $okCount
    catalogReady    = $catalogOk
    loginOk         = $loginOk
    frontendModules = (Test-Path (Join-Path $ProjectRoot 'frontend\node_modules'))
} | ConvertTo-Json | Set-Content -Path (Join-Path $CacheRoot 'deploy-status.json') -Encoding UTF8

if ($okCount -eq 4 -and $catalogOk) {
    Set-Content -Path $marker -Value (Get-Date -Format 'o') -Encoding UTF8
    Log '全部服务已就绪且曲库已导入，写入完成标记'
    Log 'DEPLOY_RESULT=SUCCESS' 'RESULT'
    exit 0
} else {
    Log '部分检查未通过，请查看 logs\ 下对应日志' 'WARN'
    Log 'DEPLOY_RESULT=PARTIAL' 'RESULT'
    exit 1
}