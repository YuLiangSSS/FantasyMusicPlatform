# 停止幻乐后端微服务
$root = Split-Path -Parent $PSScriptRoot
$logs = Join-Path $root "logs"

foreach ($name in @("gateway", "ai-service", "library-service", "music-service", "user-service")) {
    $pidFile = Join-Path $logs ("{0}.pid" -f $name)
    if (-not (Test-Path $pidFile)) { continue }
    $procId = (Get-Content $pidFile -Raw).Trim()
    if ($procId) {
        & taskkill /PID $procId /T /F 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) {
            Write-Host ">> 已停止 $name (PID $procId)" -ForegroundColor Yellow
        }
        Remove-Item $pidFile -Force
    }
}
Write-Host ">> 后端服务已全部停止" -ForegroundColor Green
