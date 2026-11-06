# 按文件名顺序执行 database/migrations/*.sql，并记录到 schema_migrations 表（可重复执行）
#
# 用法（在项目根目录执行）：
#   powershell -ExecutionPolicy Bypass -File scripts\apply-migrations.ps1
#   powershell -ExecutionPolicy Bypass -File scripts\apply-migrations.ps1 -DryRun     # 只看会执行哪些
#   powershell -ExecutionPolicy Bypass -File scripts\apply-migrations.ps1 -Force      # 忽略记录，全部重跑
#
# 说明：
# - 只做「结构升级」，不动数据；数据重置仍用 scripts\reset-db.ps1。
# - 已执行过的迁移记录在 fantasy_music.schema_migrations(version, applied_at)，不会重复执行；
#   20261103-user-no.sql 这类非幂等脚本如果没被记录过就会重复报错，所以务必用本脚本而不是手工跑。
# - 执行前建议先备份：scripts\export-db.ps1
param(
    [switch]$DryRun,
    [switch]$Force,
    [string]$Container = 'fantasy-mysql',
    [string]$Database = 'fantasy_music',
    [string]$MysqlPassword = 'Fantasy@2026'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$migrationsDir = Join-Path $root 'database\migrations'

# 把 SQL 通过管道喂给 docker exec 的原生 stdin 时，PowerShell 5.1 按 $OutputEncoding 编码，
# 默认不是 UTF-8，会导致迁移脚本里的中文（字段注释、种子数据）在入库时变成「?」。
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)

if (-not (Test-Path $migrationsDir)) {
    throw "找不到迁移目录：$migrationsDir"
}

& cmd.exe /c "docker info >nul 2>nul"
if ($LASTEXITCODE -ne 0) {
    throw 'Docker 未运行：请先启动 Docker Desktop（迁移需要 fantasy-mysql 容器）'
}

& cmd.exe /c "docker start $Container >nul 2>nul"
if ($LASTEXITCODE -ne 0) {
    throw "容器 $Container 启动失败，请先执行 scripts\start-infra.ps1 或检查 Docker Desktop"
}

Write-Host '>> 等待 MySQL 就绪 ...' -ForegroundColor Cyan
$ready = $false
for ($i = 0; $i -lt 60; $i++) {
    & cmd.exe /c "docker exec $Container mysqladmin ping -uroot -p$MysqlPassword --silent >nul 2>nul"
    if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    Start-Sleep -Seconds 2
}
if (-not $ready) {
    throw "MySQL 未能就绪，请查看 docker logs $Container"
}

# 执行一段 SQL，返回标准输出；stderr（密码警告等）忽略
function Invoke-MySql([string]$sql) {
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $out = $sql | docker exec -i $Container mysql -uroot "-p$MysqlPassword" --default-character-set=utf8mb4 -N $Database 2>$null
    $code = $LASTEXITCODE
    $ErrorActionPreference = $prev
    if ($code -ne 0) { throw "MySQL 执行失败（退出码 $code）" }
    return $out
}

function Invoke-MySqlFile([string]$path) {
    $sql = [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8)
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $sql | docker exec -i $Container mysql -uroot "-p$MysqlPassword" --default-character-set=utf8mb4 $Database 2>$null
    $code = $LASTEXITCODE
    $ErrorActionPreference = $prev
    if ($code -ne 0) { throw "执行失败（退出码 $code）：$path" }
}

# 记录表
Invoke-MySql "CREATE TABLE IF NOT EXISTS ``schema_migrations`` (
  ``version`` VARCHAR(190) NOT NULL,
  ``applied_at`` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (``version``)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已执行的数据库结构迁移（scripts/apply-migrations.ps1 维护）';" | Out-Null

$applied = @()
if (-not $Force) {
    $rows = Invoke-MySql "SELECT version FROM ``schema_migrations``;"
    if ($rows) { $applied = @($rows -split "`n" | ForEach-Object { $_.Trim() } | Where-Object { $_ }) }
}

$files = Get-ChildItem $migrationsDir -Filter '*.sql' | Sort-Object Name
if ($files.Count -eq 0) {
    Write-Host '>> database/migrations 里没有迁移文件' -ForegroundColor Yellow
    exit 0
}

$pending = @($files | Where-Object { $Force -or ($applied -notcontains $_.Name) })
Write-Host (">> 共 {0} 个迁移，待执行 {1} 个" -f $files.Count, $pending.Count) -ForegroundColor Cyan
foreach ($f in $pending) { Write-Host ("   - " + $f.Name) }

if ($pending.Count -eq 0) {
    Write-Host '>> 数据库结构已是最新' -ForegroundColor Green
    exit 0
}
if ($DryRun) {
    Write-Host '>> -DryRun：只列出待执行项，未真正执行' -ForegroundColor Yellow
    exit 0
}

foreach ($f in $pending) {
    Write-Host (">> 执行 " + $f.Name + " ...") -ForegroundColor Cyan
    Invoke-MySqlFile $f.FullName
    $escaped = $f.Name.Replace("'", "''")
    Invoke-MySql "INSERT INTO ``schema_migrations`` (``version``) VALUES ('$escaped') ON DUPLICATE KEY UPDATE ``applied_at`` = CURRENT_TIMESTAMP;" | Out-Null
    Write-Host ("   [OK] " + $f.Name) -ForegroundColor Green
}

Write-Host (">> 迁移完成，共执行 {0} 个" -f $pending.Count) -ForegroundColor Green
