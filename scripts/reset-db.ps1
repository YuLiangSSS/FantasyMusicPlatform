# 数据库重置脚本：MySQL 结构重建 / Redis 曲库索引重建 / 演示 VIP 账号续期
#
# 用法（在项目根目录执行）：
#   scripts\reset-db.ps1 -Mode Full          # 清空并重建 MySQL + Redis，然后写入演示数据（默认，需确认）
#   scripts\reset-db.ps1 -Mode Full -Force   # 同上，跳过交互确认（脚本/CI 用）
#   scripts\reset-db.ps1 -Mode Vip           # 只刷新 VIP / 内测演示账号，不清空数据
#   scripts\reset-db.ps1 -Mode Redis         # 只清空 Redis 并重启 music-service 重新导入曲库
#
# 注意：
# - Full 会删除整个 fantasy_music 数据库，请先用 scripts\export-db.ps1 备份重要数据；
# - 本脚本只操作 fantasy-mysql / fantasy-redis 两个容器，不会删除容器；
# - 演示账号：fantasy/fantasy123、vip_member/vip123456、internal_test/test123456、admin/admin123456（管理员）。
param(
    [ValidateSet('Full', 'Vip', 'Redis')]
    [string]$Mode = 'Full',
    [switch]$Force,
    [switch]$SkipSeed,
    [switch]$Rebuild
)

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
$mysqlContainer = "fantasy-mysql"
$redisContainer = "fantasy-redis"
$mysqlPassword = "Fantasy@2026"
$dbName = "fantasy_music"

function Assert-Docker {
    & cmd.exe /c "docker info >nul 2>nul"
    if ($LASTEXITCODE -ne 0) {
        throw "Docker 未运行：请先启动 Docker Desktop"
    }
}

function Start-Container([string]$name) {
    & cmd.exe /c "docker start $name >nul 2>nul"
    if ($LASTEXITCODE -ne 0) {
        throw "容器 $name 启动失败：请先执行一次 scripts\start-infra.ps1 创建容器，或检查 Docker Desktop"
    }
}

function Wait-MySql {
    Write-Host ">> 等待 MySQL 就绪 ..." -ForegroundColor Cyan
    for ($i = 0; $i -lt 60; $i++) {
        & cmd.exe /c "docker exec $mysqlContainer mysqladmin ping -uroot -p$mysqlPassword --silent >nul 2>nul"
        if ($LASTEXITCODE -eq 0) { return }
        Start-Sleep -Seconds 2
    }
    throw "MySQL 未能就绪，请查看 docker logs $mysqlContainer"
}

function Wait-Gateway {
    Write-Host ">> 等待网关就绪 ..." -ForegroundColor Cyan
    for ($i = 0; $i -lt 60; $i++) {
        try {
            $health = Invoke-RestMethod -Uri "http://127.0.0.1:8080/actuator/health" -TimeoutSec 2
            if ($health.status -eq "UP") { return }
        } catch { }
        Start-Sleep -Seconds 2
    }
    throw "网关未就绪，请查看 logs\ 下的服务日志"
}

function Wait-Service([int]$port) {
    Write-Host ">> 等待服务 $port 就绪 ..." -ForegroundColor Cyan
    for ($i = 0; $i -lt 60; $i++) {
        try {
            $health = Invoke-RestMethod -Uri "http://127.0.0.1:$port/actuator/health" -TimeoutSec 2
            if ($health.status -eq "UP") { return }
        } catch { }
        Start-Sleep -Seconds 2
    }
    throw "端口 $port 的服务未就绪，请查看 logs\ 下的服务日志"
}

function Get-Python {
    $python = Get-Command python -ErrorAction SilentlyContinue
    if ($python) { return $python.Source }
    $py = Get-Command py -ErrorAction SilentlyContinue
    if ($py) { return $py.Source }
    throw "未找到 Python，请安装 Python 3 并加入 PATH"
}

# PowerShell 5.1 会把原生命令的 stderr（如 MySQL 的密码警告）当成终止错误，
# 这里临时切到 Continue，执行完再恢复，避免脚本被警告打断。
function Invoke-MySql([string]$sql) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    docker exec $mysqlContainer mysql -uroot "-p$mysqlPassword" -e $sql 2>$null | Out-Null
    $code = $LASTEXITCODE
    $ErrorActionPreference = $previous
    if ($code -ne 0) {
        throw "MySQL 执行失败：$sql"
    }
}

# 补齐 t_user.user_no（对外用户 ID）：老库或直接 SQL 插入的账号可能为空。
# 规则与 database/migrations/20261103-user-no.sql 一致：10000000 + id。
function Repair-UserNo {
    $sql = "UPDATE $dbName.t_user SET user_no = CAST(10000000 + id AS CHAR) WHERE user_no IS NULL;"
    Invoke-MySql $sql
    Write-Host ">> 已补齐缺失的对外用户 ID（user_no）" -ForegroundColor DarkGray
}

function Invoke-RedisFlush {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    docker exec $redisContainer redis-cli FLUSHDB 2>$null | Out-Null
    $code = $LASTEXITCODE
    $ErrorActionPreference = $previous
    if ($code -ne 0) {
        throw "清空 Redis 失败，请确认 fantasy-redis 正常运行"
    }
}

function Start-BackendIfNeeded {
    try {
        $health = Invoke-RestMethod -Uri "http://127.0.0.1:8080/actuator/health" -TimeoutSec 2
        if ($health.status -eq "UP") { return }
    } catch { }

    Write-Host ">> 启动后端 ..." -ForegroundColor Cyan
    & (Join-Path $PSScriptRoot 'start-dev.ps1') -Rebuild:$Rebuild
}

function Confirm-Reset([string]$message) {
    if ($Force) { return }
    Write-Host ""
    Write-Host $message -ForegroundColor Yellow
    $answer = Read-Host "确认请输入 YES"
    if ($answer -ne "YES") {
        throw "已取消"
    }
}

Assert-Docker

if ($Mode -eq "Full") {
    Confirm-Reset "将清空 MySQL 数据库 [$dbName] 和 Redis 数据，并重新写入演示账号/歌单/论坛数据。"
    Start-Container $mysqlContainer
    Start-Container $redisContainer
    Wait-MySql

    Write-Host ">> 停止后端 ..." -ForegroundColor Cyan
    & (Join-Path $PSScriptRoot 'stop-backend.ps1')

    Write-Host ">> 重建 MySQL 数据库 ..." -ForegroundColor Cyan
    Invoke-MySql "DROP DATABASE IF EXISTS $dbName; CREATE DATABASE $dbName CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

    Write-Host ">> 清空 Redis ..." -ForegroundColor Cyan
    Invoke-RedisFlush

    Write-Host ">> 启动后端（建表 + 曲库种子自动导入）..." -ForegroundColor Cyan
    & (Join-Path $PSScriptRoot 'start-dev.ps1') -Rebuild:$Rebuild
    Wait-Gateway

    if (-not $SkipSeed) {
        $python = Get-Python
        Write-Host ">> 写入演示账号、收藏、歌单和播放记录 ..." -ForegroundColor Cyan
        & $python (Join-Path $PSScriptRoot 'seed_demo_data.py')
        if ($LASTEXITCODE -ne 0) { throw "seed_demo_data.py 执行失败，请查看上方输出" }

        Write-Host ">> 写入 VIP / 内测账号与论坛演示数据 ..." -ForegroundColor Cyan
        & $python (Join-Path $PSScriptRoot 'seed_vip_accounts.py')
        if ($LASTEXITCODE -ne 0) { throw "seed_vip_accounts.py 执行失败，请查看上方输出" }
    }

    Repair-UserNo

    Write-Host ""
    Write-Host ">> 数据库重置完成" -ForegroundColor Green
    Write-Host "   MySQL：$dbName（表结构由服务启动时自动创建）"
    Write-Host "   Redis：已清空，曲库索引已由 music-service 从 catalog.json 重新导入"
    if (-not $SkipSeed) {
        Write-Host "   演示账号：fantasy/fantasy123、vip_member/vip123456、internal_test/test123456"
    }
    exit 0
}

if ($Mode -eq "Vip") {
    Start-Container $mysqlContainer
    Start-Container $redisContainer
    Wait-MySql
    Start-BackendIfNeeded

    $python = Get-Python
    Write-Host ">> 刷新 VIP / 内测演示账号（不清空其他数据）..." -ForegroundColor Cyan
    & $python (Join-Path $PSScriptRoot 'seed_vip_accounts.py')
    if ($LASTEXITCODE -ne 0) { throw "seed_vip_accounts.py 执行失败，请查看上方输出" }

    Repair-UserNo

    Write-Host ""
    Write-Host ">> VIP 演示账号已刷新" -ForegroundColor Green
    Write-Host "   vip_member    ：VIP，到期时间 = 当前时间 + 2 天"
    Write-Host "   internal_test ：TESTER / VIP，到期时间 = 当前时间 + 365 天"
    Write-Host "   其他用户数据保持不变"
    exit 0
}

if ($Mode -eq "Redis") {
    Start-Container $mysqlContainer
    Start-Container $redisContainer

    Write-Host ">> 停止 music-service ..." -ForegroundColor Cyan
    $pidFile = Join-Path $root "logs\music-service.pid"
    if (Test-Path $pidFile) {
        $procId = (Get-Content $pidFile -Raw).Trim()
        if ($procId) {
            & cmd.exe /c "taskkill /PID $procId /T /F >nul 2>nul"
        }
        Remove-Item $pidFile -Force
    }

    Write-Host ">> 清空 Redis ..." -ForegroundColor Cyan
    Invoke-RedisFlush

    Write-Host ">> 以 dev profile 启动 music-service（自动重新导入曲库）..." -ForegroundColor Cyan
    & (Join-Path $PSScriptRoot 'start-dev.ps1') -Services music -Rebuild:$Rebuild
    Wait-Service 8082

    Write-Host ">> Redis 已重置，曲库索引已重新导入" -ForegroundColor Green
    exit 0
}
