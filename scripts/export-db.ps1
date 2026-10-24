# 导出 MySQL：默认导出完整数据快照；-SchemaOnly 只导出建库建表脚本
#
# 用法：
#   scripts\export-db.ps1                 # database\backup\fantasy_music_<时间>.sql（结构 + 数据）
#   scripts\export-db.ps1 -SchemaOnly      # database\mysql-schema.sql（仅结构，重建空库用）
#
# 还原完整快照：
#   cmd /c "docker exec -i fantasy-mysql mysql -uroot -pFantasy@2026 < database\backup\xxx.sql"
param(
    [string]$OutDir,
    [switch]$SchemaOnly
)

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
$mysqlContainer = "fantasy-mysql"
$mysqlPassword = "Fantasy@2026"
$dbName = "fantasy_music"

if (-not $OutDir) {
    $OutDir = Join-Path $root "database\backup"
}
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

& cmd.exe /c "docker info >nul 2>nul"
if ($LASTEXITCODE -ne 0) {
    throw "Docker 未运行：请先启动 Docker Desktop"
}
& cmd.exe /c "docker start $mysqlContainer >nul 2>nul"
if ($LASTEXITCODE -ne 0) {
    throw "容器 $mysqlContainer 启动失败，请先执行 scripts\start-infra.ps1"
}
for ($i = 0; $i -lt 60; $i++) {
    & cmd.exe /c "docker exec $mysqlContainer mysqladmin ping -uroot -p$mysqlPassword --silent >nul 2>nul"
    if ($LASTEXITCODE -eq 0) { break }
    Start-Sleep -Seconds 2
    if ($i -eq 59) { throw "MySQL 未能就绪" }
}

$timestamp = Get-Date -Format "yyyyMMdd-HHmmss"
if ($SchemaOnly) {
    $file = Join-Path $root "database\mysql-schema.sql"
} else {
    $file = Join-Path $OutDir "fantasy_music_$timestamp.sql"
}

$dumpArgs = "--databases $dbName --single-transaction --routines --triggers --default-character-set=utf8mb4 --set-gtid-purged=OFF"
if ($SchemaOnly) {
    $dumpArgs = "--no-data " + $dumpArgs
}

Write-Host ">> 正在导出 MySQL ..." -ForegroundColor Cyan
& cmd.exe /c "docker exec $mysqlContainer mysqldump -uroot -p$mysqlPassword $dumpArgs > `"$file`" 2>nul"
if ($LASTEXITCODE -ne 0) {
    throw "mysqldump 执行失败，请检查容器状态"
}

$item = Get-Item $file
if ($item.Length -le 0) {
    throw "导出文件为空：$file"
}

Write-Host ">> 导出完成：$file（$([math]::Round($item.Length / 1KB, 1)) KB）" -ForegroundColor Green
if ($SchemaOnly) {
    Write-Host "   这是仅结构脚本，可重复导入，不会清空数据。"
} else {
    Write-Host "   还原命令："
    Write-Host "   cmd /c `"docker exec -i $mysqlContainer mysql -uroot -p$mysqlPassword < `"$file`"`""
}
