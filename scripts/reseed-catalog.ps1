# 重新导入曲库种子数据到 Redis（修改 catalog.json 后使用）
param(
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root "backend"
$logs = Join-Path $root "logs"

$pidFile = Join-Path $logs "music-service.pid"
if (Test-Path $pidFile) {
    $procId = (Get-Content $pidFile -Raw).Trim()
    if ($procId) {
        & taskkill /PID $procId /T /F 2>$null | Out-Null
        Write-Host ">> 已停止 music-service (PID $procId)" -ForegroundColor Yellow
    }
    Remove-Item $pidFile -Force
}
Start-Sleep -Seconds 2

if (-not $SkipBuild) {
    Write-Host ">> 重新打包 music-service ..." -ForegroundColor Cyan
    Push-Location $backend
    & mvn -B -q -pl fantasy-music-service -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw "打包失败" }
    Pop-Location
}

Write-Host ">> 清空 Redis 曲库数据 ..." -ForegroundColor Cyan
& docker exec fantasy-redis redis-cli FLUSHDB | Out-Null

$jar = (Resolve-Path (Join-Path $backend "fantasy-music-service\target\fantasy-music-service.jar")).Path
$out = Join-Path $logs "music-service.log"
$err = Join-Path $logs "music-service.err.log"
$command = "java -Xms256m -Xmx768m -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai -jar `"$jar`" > `"$out`" 2> `"$err`""
$result = Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{
    CommandLine      = "cmd.exe /c $command"
    CurrentDirectory = $root
}
Set-Content -Path $pidFile -Value $result.ProcessId -Encoding ascii
Write-Host ">> 启动 music-service (PID $($result.ProcessId))" -ForegroundColor Green

for ($i = 0; $i -lt 60; $i++) {
    try {
        $health = Invoke-RestMethod -Uri "http://127.0.0.1:8082/actuator/health" -TimeoutSec 2
        if ($health.status -eq "UP") {
            Write-Host ">> 曲库服务已就绪，种子数据导入完成" -ForegroundColor Green
            exit 0
        }
    } catch { Start-Sleep -Seconds 1 }
}
Write-Host ">> 启动超时，请查看 logs/music-service.log" -ForegroundColor Red
exit 1
