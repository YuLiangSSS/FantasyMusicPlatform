# 查看局域网地址与后端连通性（不需要管理员权限）
$port = 8080
$paths = @("/api/meta/config")

Write-Host "=== 本机网络 ===" -ForegroundColor Cyan
Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } |
    Select-Object InterfaceAlias, IPAddress, PrefixLength |
    Format-Table -AutoSize

$ips = Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } |
    Select-Object -ExpandProperty IPAddress

Write-Host "=== 端口监听 ===" -ForegroundColor Cyan
$listen = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue
if ($listen) {
    Write-Host ">> 网关 $port 端口已监听（服务已启动）" -ForegroundColor Green
} else {
    Write-Host ">> 网关 $port 端口未监听：请先执行 scripts\start-backend.ps1" -ForegroundColor Red
}

Write-Host "=== 连通性自检 ===" -ForegroundColor Cyan
foreach ($ip in $ips) {
    try {
        $resp = Invoke-RestMethod -Uri ("http://{0}:{1}/api/meta/config" -f $ip, $port) -TimeoutSec 3
        Write-Host ("   [OK] http://{0}:{1}  -> {2}" -f $ip, $port, $resp.data.platformName) -ForegroundColor Green
    } catch {
        Write-Host ("   [FAIL] http://{0}:{1}  无法访问" -f $ip, $port) -ForegroundColor Yellow
    }
}

Write-Host "=== 防火墙规则 ===" -ForegroundColor Cyan
$rule = Get-NetFirewallRule -DisplayName "Fantasy Music Gateway 8080 (LAN)" -ErrorAction SilentlyContinue
if ($rule) {
    Write-Host ">> 已存在放行规则；若手机仍连不上，请确认当前网络类型为「专用网络」" -ForegroundColor Green
} else {
    Write-Host ">> 尚未添加放行规则，请以管理员身份运行 scripts\open-firewall.ps1" -ForegroundColor Yellow
}

Write-Host ""
Write-Host "手机 App 服务器地址示例：" -ForegroundColor Cyan
foreach ($ip in $ips) {
    Write-Host ("   http://{0}:{1}" -f $ip, $port)
}
