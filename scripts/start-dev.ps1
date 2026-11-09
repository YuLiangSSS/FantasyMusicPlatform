# dev-lite 一键启动：只启动 MySQL / Redis（不启动 Nacos），后端以 dev profile 运行
# 用法：
#   scripts\start-dev.ps1                          # 全部 5 个服务（含 AI 内容安全服务）
#   scripts\start-dev.ps1 -Services user,library   # 只启动需要改的服务
#   scripts\start-dev.ps1 -Services user,music,library,ai,gateway -Rebuild
param(
    [string[]]$Services = @('user', 'music', 'library', 'ai', 'gateway'),
    [switch]$Rebuild,
    [switch]$SkipWait
)

$ErrorActionPreference = "Stop"

# 1. Docker 必须可用（MySQL / Redis 容器）
& cmd.exe /c "docker info >nul 2>nul"
if ($LASTEXITCODE -ne 0) {
    throw "Docker 未运行：请先启动 Docker Desktop（dev-lite 需要 fantasy-mysql / fantasy-redis 容器）"
}

# 2. 启动 MySQL / Redis（容器不存在时会给出提示）
foreach ($name in @('fantasy-mysql', 'fantasy-redis')) {
    & cmd.exe /c "docker start $name >nul 2>nul"
    if ($LASTEXITCODE -ne 0) {
        throw "容器 $name 启动失败：请先执行一次 scripts\start-infra.ps1 创建容器，或检查 Docker Desktop"
    }
    Write-Host ">> 已启动容器 $name" -ForegroundColor Green
}

# 3. 等待 MySQL 可以接受连接
Write-Host ">> 等待 MySQL 就绪 ..." -ForegroundColor Cyan
$mysqlReady = $false
for ($i = 0; $i -lt 60; $i++) {
    & cmd.exe /c "docker exec fantasy-mysql mysqladmin ping -uroot -pFantasy@2026 --silent >nul 2>nul"
    if ($LASTEXITCODE -eq 0) {
        $mysqlReady = $true
        break
    }
    Start-Sleep -Seconds 2
}
if (-not $mysqlReady) {
    throw "MySQL 未能就绪，请查看 docker logs fantasy-mysql"
}

# 4. 按需启动后端（dev profile：关闭 Nacos，本地静态服务发现）
& (Join-Path $PSScriptRoot 'start-backend.ps1') -Services $Services -Profile dev -Rebuild:$Rebuild -SkipWait:$SkipWait

Write-Host ""
Write-Host ">> dev-lite 启动完成（未使用 Nacos）" -ForegroundColor Green
Write-Host "   网关：http://127.0.0.1:8080"
Write-Host "   前端：cd frontend; npm run dev"
Write-Host "   停止：scripts\stop-backend.ps1"
Write-Host "   需要完整 Nacos 环境时：scripts\start-infra.ps1 + scripts\start-backend.ps1"
