# 启动基础设施：Redis / MySQL / Nacos（Docker）
$ErrorActionPreference = "Stop"

Write-Host ">> 启动 Redis (6380，容器 fantasy-redis) ..." -ForegroundColor Cyan
$redis = docker ps -a --format "{{.Names}}" | Where-Object { $_ -eq "fantasy-redis" }
if (-not $redis) {
    docker run -d --name fantasy-redis -p 6380:6379 -v fantasy_redis_data:/data redis:latest --appendonly yes | Out-Null
} else {
    docker start fantasy-redis | Out-Null
}

Write-Host ">> 启动 MySQL (3307) ..." -ForegroundColor Cyan
$mysql = docker ps -a --format "{{.Names}}" | Where-Object { $_ -eq "fantasy-mysql" }
if (-not $mysql) {
    docker run -d --name fantasy-mysql `
        -e MYSQL_ROOT_PASSWORD=Fantasy@2026 `
        -e MYSQL_DATABASE=fantasy_music `
        -p 3307:3306 `
        -v fantasy_mysql_data:/var/lib/mysql `
        mysql:8.0 `
        --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci | Out-Null
} else {
    docker start fantasy-mysql | Out-Null
}

Write-Host ">> 启动 Nacos 2.5.4 (8848) ..." -ForegroundColor Cyan
$nacos = docker ps -a --format "{{.Names}}" | Where-Object { $_ -eq "fantasy-nacos" }
if (-not $nacos) {
    docker run -d --name fantasy-nacos `
        -e MODE=standalone -e NACOS_AUTH_ENABLE=false `
        -p 8848:8848 -p 9848:9848 nacos/nacos-server:v2.5.4 | Out-Null
} else {
    docker start fantasy-nacos | Out-Null
}

Write-Host ">> 等待 MySQL 就绪 ..." -ForegroundColor Cyan
# docker 会把「命令行传密码不安全」之类的告警写到 stderr，
# 在 $ErrorActionPreference=Stop 下 PowerShell 5.1 会把它当成终止性错误直接中断脚本
$prevEap = $ErrorActionPreference
$ErrorActionPreference = "Continue"
for ($i = 0; $i -lt 60; $i++) {
    docker exec fantasy-mysql mysqladmin ping -uroot -pFantasy@2026 --silent 2>$null | Out-Null
    if ($LASTEXITCODE -eq 0) { break }
    Start-Sleep -Seconds 2
}
$ErrorActionPreference = $prevEap

Write-Host ">> 等待 Nacos 就绪 ..." -ForegroundColor Cyan
for ($i = 0; $i -lt 60; $i++) {
    try {
        $r = Invoke-RestMethod -Uri "http://127.0.0.1:8848/nacos/v1/console/health/readiness" -TimeoutSec 2
        if ($r -eq "OK") { break }
    } catch { Start-Sleep -Seconds 2 }
}

docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
Write-Host ">> 基础设施已就绪：Redis 6380 (fantasy-redis) / MySQL 3307 / Nacos 8848" -ForegroundColor Green
