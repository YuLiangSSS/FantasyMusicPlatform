<#
.SYNOPSIS
    只启动本项目的 MySQL(3307) / Redis(6380) 容器。

.DESCRIPTION
    scripts\start-infra.ps1 会额外创建 fantasy-nacos 容器（占用 8848），
    和本机 E:\nacos 的原生 Nacos 冲突。日常开发（dev-lite）只需要 MySQL + Redis，
    所以单独提供这个脚本：

      1. 等 Docker Desktop 引擎就绪（没在运行会尝试拉起 Docker Desktop）
      2. fantasy-mysql / fantasy-redis 不存在时按标准参数创建
      3. 启动容器，等 MySQL 可接受连接，用 PING 校验 Redis

    幂等：重复执行只会「启动」已存在的容器，不会重建、不会丢数据。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\start-infra-lite.ps1

.EXAMPLE
    # 引擎起得慢时放宽等待时间
    powershell -ExecutionPolicy Bypass -File scripts\start-infra-lite.ps1 -WaitSeconds 300
#>
param(
    [int]$WaitSeconds = 180,
    [switch]$Restart
)

$ErrorActionPreference = 'Stop'
$mysqlContainer = 'fantasy-mysql'
$redisContainer = 'fantasy-redis'
$mysqlPassword  = 'Fantasy@2026'
$dbName         = 'fantasy_music'

function Write-Step([string]$Message) { Write-Host ">> $Message" -ForegroundColor Cyan }
function Write-Ok([string]$Message)   { Write-Host "   $Message" -ForegroundColor Green }
function Write-Warn2([string]$Message) { Write-Host "   $Message" -ForegroundColor Yellow }

# 原生命令统一走 cmd 重定向，避免 PowerShell 把 stderr 当终止错误
function Invoke-DockerQuiet([string]$Arguments) {
    & cmd.exe /c ("docker {0} >nul 2>nul" -f $Arguments)
    return $LASTEXITCODE
}

function Get-DockerOutput([string]$Arguments) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $out = & cmd.exe /c ("docker {0} 2>nul" -f $Arguments) 2>$null
    } catch {
        $out = @()
    } finally {
        $ErrorActionPreference = $prev
    }
    return @($out)
}

# ------------------------------------------------------------------ docker CLI
Write-Step '检查 docker 命令'
$dockerCli = (Get-Command docker -ErrorAction SilentlyContinue).Source
if (-not $dockerCli) {
    foreach ($candidate in @(
        'E:\Docker\DockerDesktop\resources\bin\docker.exe',
        'C:\Program Files\Docker\Docker\resources\bin\docker.exe'
    )) {
        if (Test-Path $candidate) { $dockerCli = $candidate; break }
    }
}
if (-not $dockerCli) {
    throw '未找到 docker 命令。请确认 Docker Desktop 已安装（E:\Docker\DockerDesktop），并重开一个终端让 PATH 生效。'
}
Write-Ok $dockerCli

# ------------------------------------------------------------------ 引擎
Write-Step '等待 Docker 引擎就绪'
$deadline = (Get-Date).AddSeconds($WaitSeconds)
$engineOk = $false
$triedStart = $false
while ((Get-Date) -lt $deadline) {
    if ((Invoke-DockerQuiet 'info') -eq 0) { $engineOk = $true; break }

    if (-not $triedStart) {
        $desktop = @(
            'E:\Docker\DockerDesktop\Docker Desktop.exe',
            'C:\Program Files\Docker\Docker\Docker Desktop.exe'
        ) | Where-Object { Test-Path $_ } | Select-Object -First 1
        if ($desktop) {
            Write-Warn2 '引擎未运行，正在拉起 Docker Desktop ...'
            Start-Process -FilePath $desktop | Out-Null
            $triedStart = $true
        } else {
            Write-Warn2 '未找到 Docker Desktop.exe，请手动打开 Docker Desktop'
            $triedStart = $true
        }
    }

    Start-Sleep -Seconds 3
}
if (-not $engineOk) {
    throw ("Docker 引擎 {0} 秒内未就绪。请手动打开 Docker Desktop，等鲸鱼图标变绿后再执行本脚本。" -f $WaitSeconds)
}
Write-Ok '引擎就绪'

# ------------------------------------------------------------------ 容器
function Test-ContainerExists([string]$Name) {
    return ((Get-DockerOutput ('ps -a --format "{{{{.Names}}}}"') | ForEach-Object { "$_".Trim() }) -contains $Name)
}

function Start-OrCreate([string]$Name, [string]$RunArguments) {
    if (Test-ContainerExists $Name) {
        if ($Restart) {
            Invoke-DockerQuiet ("restart {0}" -f $Name) | Out-Null
            Write-Ok ("已重启 {0}" -f $Name)
        } else {
            $code = Invoke-DockerQuiet ("start {0}" -f $Name)
            if ($code -eq 0) { Write-Ok ("已启动 {0}" -f $Name) }
            else { Write-Warn2 ("{0} 启动返回 {1}（可能已在运行）" -f $Name, $code) }
        }
    } else {
        Write-Warn2 ("{0} 不存在，正在创建 ..." -f $Name)
        $code = & cmd.exe /c ("docker {0} >nul 2>nul" -f $RunArguments)
        if ($LASTEXITCODE -ne 0) { throw ("创建 {0} 失败，请手动执行：docker run {1}" -f $Name, $RunArguments) }
        Write-Ok ("已创建并启动 {0}" -f $Name)
    }
}

Write-Step '启动 MySQL / Redis 容器'
Start-OrCreate $mysqlContainer ('run -d --name {0} -e MYSQL_ROOT_PASSWORD={1} -e MYSQL_DATABASE={2} -p 3307:3306 -v fantasy_mysql_data:/var/lib/mysql mysql:8.0 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci' -f $mysqlContainer, $mysqlPassword, $dbName)
Start-OrCreate $redisContainer ('run -d --name {0} -p 6380:6379 -v fantasy_redis_data:/data redis:latest --appendonly yes' -f $redisContainer)

# ------------------------------------------------------------------ 等待就绪
Write-Step '等待 MySQL 就绪（首次启动要初始化数据目录，最多 2 分钟）'
$mysqlReady = $false
for ($i = 0; $i -lt 60; $i++) {
    $code = Invoke-DockerQuiet ("exec {0} mysqladmin ping -uroot -p{1} --silent" -f $mysqlContainer, $mysqlPassword)
    if ($code -eq 0) { $mysqlReady = $true; break }
    Start-Sleep -Seconds 2
}
if (-not $mysqlReady) { throw ("MySQL 未就绪，查看日志：docker logs {0}" -f $mysqlContainer) }
Write-Ok 'MySQL 就绪（127.0.0.1:3307）'

Write-Step '校验 Redis'
$redisOk = $false
for ($i = 0; $i -lt 15; $i++) {
    $code = Invoke-DockerQuiet ("exec {0} redis-cli PING" -f $redisContainer)
    if ($code -eq 0) { $redisOk = $true; break }
    Start-Sleep -Seconds 2
}
if ($redisOk) { Write-Ok 'Redis 就绪（127.0.0.1:6380）' } else { Write-Warn2 "Redis 未响应 PING，查看日志：docker logs $redisContainer" }

Write-Host ''
Write-Host '>> 基础设施已就绪：MySQL 3307 / Redis 6380（未启动 Nacos 容器）' -ForegroundColor Green
Write-Host '   需要 Nacos：powershell -ExecutionPolicy Bypass -File E:\nacos\start-nacos.ps1' -ForegroundColor DarkGray
Write-Host '   起后端：  powershell -ExecutionPolicy Bypass -File scripts\start-dev.ps1' -ForegroundColor DarkGray
