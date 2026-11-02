<#
.SYNOPSIS
    开机自检并拉起本项目的基础设施（Docker Desktop → MySQL/Redis → Nacos）。

.DESCRIPTION
    由 install-autostart.ps1 注册到「启动」文件夹，登录后自动执行（无窗口）。
    也可以手动跑：powershell -ExecutionPolicy Bypass -File scripts\boot-infra.ps1

    步骤：
      1. Docker 引擎未就绪时拉起 Docker Desktop 并等待（默认最多 4 分钟）
      2. 给 fantasy-mysql / fantasy-redis 设置 restart=unless-stopped（只需生效一次）
      3. 容器不存在则创建，存在则 start；等 MySQL 可连接
      4. 8848 未监听时拉起 E:\nacos 的原生 Nacos
      5. 可选：-StartBackend 时再用 start-dev.ps1 起四个后端服务

    全部日志写入 logs\boot-infra.log，开机后想看结果直接翻这个文件。
#>
param(
    [switch]$StartBackend,
    [int]$WaitSeconds = 240
)

$ErrorActionPreference = 'Continue'
$root    = Split-Path -Parent $PSScriptRoot
$logDir  = Join-Path $root 'logs'
$logFile = Join-Path $logDir 'boot-infra.log'
$mysqlContainer = 'fantasy-mysql'
$redisContainer = 'fantasy-redis'
$mysqlPassword  = 'Fantasy@2026'
$nacosScript    = 'E:\nacos\start-nacos.ps1'

if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Path $logDir -Force | Out-Null }

function Log([string]$Message, [string]$Level = 'INFO') {
    $line = '[{0}][{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    if (Test-Path $logFile) {
        if ((Get-Item $logFile).Length -gt 512KB) { Remove-Item $logFile -Force -ErrorAction SilentlyContinue }
    }
    Add-Content -Path $logFile -Value $line -Encoding UTF8
    Write-Host $line
}

function Test-Port([int]$Port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try { $client.Connect('127.0.0.1', $Port); return $true }
    catch { return $false }
    finally { $client.Close() }
}

function Invoke-DockerQuiet([string]$Arguments) {
    & cmd.exe /c ("docker {0} >nul 2>nul" -f $Arguments)
    return $LASTEXITCODE
}

function Get-DockerNames {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { $out = & cmd.exe /c 'docker ps -a --format "{{.Names}}" 2>nul' 2>$null } catch { $out = @() }
    $ErrorActionPreference = $prev
    return @($out | ForEach-Object { "$_".Trim() })
}

Log '================ 开机基础设施自检开始 ================'

# ------------------------------------------------------------------ 1. Docker
$dockerCli = (Get-Command docker -ErrorAction SilentlyContinue).Source
if (-not $dockerCli) {
    foreach ($candidate in @(
        'E:\Docker\DockerDesktop\resources\bin\docker.exe',
        'C:\Program Files\Docker\Docker\resources\bin\docker.exe'
    )) { if (Test-Path $candidate) { $dockerCli = $candidate; break } }
}
if (-not $dockerCli) { Log '未找到 docker 命令，跳过（Docker Desktop 可能未安装）' 'FAIL'; exit 1 }
# 让后面的 `docker xxx` 调用一定能找到命令（登录自启时 PATH 可能还没刷新）
$dockerBin = Split-Path $dockerCli -Parent
if (($env:Path -split ';') -notcontains $dockerBin) { $env:Path = "$dockerBin;$env:Path" }
Log ("docker: {0}" -f $dockerCli)

$deadline = (Get-Date).AddSeconds($WaitSeconds)
$engineOk = $false
$startedDesktop = $false
while ((Get-Date) -lt $deadline) {
    if ((Invoke-DockerQuiet 'info') -eq 0) { $engineOk = $true; break }
    if (-not $startedDesktop) {
        $desktop = @(
            'E:\Docker\DockerDesktop\Docker Desktop.exe',
            'C:\Program Files\Docker\Docker\Docker Desktop.exe'
        ) | Where-Object { Test-Path $_ } | Select-Object -First 1
        if ($desktop) {
            Log 'Docker 引擎未就绪，拉起 Docker Desktop ...'
            Start-Process -FilePath $desktop | Out-Null
        } else {
            Log '未找到 Docker Desktop.exe' 'WARN'
        }
        $startedDesktop = $true
    }
    Start-Sleep -Seconds 3
}
if (-not $engineOk) { Log ("Docker 引擎 {0} 秒内未就绪，放弃后续步骤" -f $WaitSeconds) 'FAIL'; exit 1 }
Log 'Docker 引擎就绪'

# ------------------------------------------------------------------ 2. 容器
$names = Get-DockerNames
if ($names -contains $mysqlContainer -or $names -contains $redisContainer) {
    # 只需生效一次；失败不影响启动（例如旧版本 Docker）
    Invoke-DockerQuiet ("update --restart unless-stopped {0} {1}" -f $mysqlContainer, $redisContainer) | Out-Null
}

if ($names -contains $mysqlContainer) {
    Invoke-DockerQuiet ("start {0}" -f $mysqlContainer) | Out-Null
    Log ("已启动 {0}" -f $mysqlContainer)
} else {
    Log ("{0} 不存在，正在创建 ..." -f $mysqlContainer) 'WARN'
    Invoke-DockerQuiet ('run -d --name {0} -e MYSQL_ROOT_PASSWORD={1} -e MYSQL_DATABASE=fantasy_music -p 3307:3306 -v fantasy_mysql_data:/var/lib/mysql mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci' -f $mysqlContainer, $mysqlPassword) | Out-Null
}

if ($names -contains $redisContainer) {
    Invoke-DockerQuiet ("start {0}" -f $redisContainer) | Out-Null
    Log ("已启动 {0}" -f $redisContainer)
} else {
    Log ("{0} 不存在，正在创建 ..." -f $redisContainer) 'WARN'
    Invoke-DockerQuiet ('run -d --name {0} -p 6380:6379 -v fantasy_redis_data:/data redis:latest --appendonly yes' -f $redisContainer) | Out-Null
}

Log '等待 MySQL 就绪 ...'
$mysqlOk = $false
for ($i = 0; $i -lt 60; $i++) {
    if ((Invoke-DockerQuiet ("exec {0} mysqladmin ping -uroot -p{1} --silent" -f $mysqlContainer, $mysqlPassword)) -eq 0) { $mysqlOk = $true; break }
    Start-Sleep -Seconds 2
}
if ($mysqlOk) { Log 'MySQL 就绪（3307）' } else { Log 'MySQL 未就绪，见 docker logs fantasy-mysql' 'FAIL' }

if ((Invoke-DockerQuiet ("exec {0} redis-cli PING" -f $redisContainer)) -eq 0) { Log 'Redis 就绪（6380）' } else { Log 'Redis 未响应，见 docker logs fantasy-redis' 'WARN' }

# ------------------------------------------------------------------ 3. Nacos
if (Test-Port 8848) {
    Log 'Nacos 已在监听 8848'
} elseif (Test-Path $nacosScript) {
    Log '启动 Nacos ...'
    Start-Process -FilePath 'powershell.exe' `
        -ArgumentList @('-NoProfile', '-WindowStyle', 'Hidden', '-ExecutionPolicy', 'Bypass', '-File', $nacosScript) | Out-Null
    $nacosOk = $false
    for ($i = 0; $i -lt 45; $i++) {
        Start-Sleep -Seconds 2
        try {
            $r = Invoke-RestMethod -Uri 'http://127.0.0.1:8848/nacos/v1/console/health/readiness' -TimeoutSec 3
            if ($r -eq 'OK') { $nacosOk = $true; break }
        } catch { }
    }
    if ($nacosOk) { Log 'Nacos 就绪（8848）' } else { Log 'Nacos 90 秒内未就绪，见 E:\nacos\logs\start.out' 'WARN' }
} else {
    Log ("未找到 {0}，跳过 Nacos" -f $nacosScript) 'WARN'
}

# ------------------------------------------------------------------ 4. 可选：后端
if ($StartBackend) {
    $startDev = Join-Path $PSScriptRoot 'start-dev.ps1'
    if (Test-Path $startDev) {
        Log '按参数启动后端（start-dev.ps1）...'
        & $startDev
        Log ("start-dev exit={0}" -f $LASTEXITCODE)
    } else {
        Log '未找到 start-dev.ps1' 'WARN'
    }
}

Log '================ 开机基础设施自检结束 ================'
