# 查看局域网地址与前后端连通性（不需要管理员权限）
$apiPort = 8080
$webPort = 5173

Write-Host "=== 本机网络 ===" -ForegroundColor Cyan
Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } |
    Select-Object InterfaceAlias, IPAddress, PrefixLength |
    Format-Table -AutoSize

$ips = Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } |
    Select-Object -ExpandProperty IPAddress

Write-Host "=== 端口监听 ===" -ForegroundColor Cyan
foreach ($port in @($apiPort, $webPort)) {
    $listen = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue
    if ($listen) {
        $label = if ($port -eq $apiPort) { "网关（后端）" } else { "前端 dev server" }
        Write-Host (">> {0} 端口已监听：{1}" -f $port, $label) -ForegroundColor Green
    } else {
        $hint = if ($port -eq $apiPort) { "请先执行 scripts\start-backend.ps1" } else { "请在 frontend 目录执行 npm run dev" }
        Write-Host (">> {0} 端口未监听：{1}" -f $port, $hint) -ForegroundColor Red
    }
}

Write-Host "=== 后端连通性自检 ===" -ForegroundColor Cyan
foreach ($ip in $ips) {
    try {
        $resp = Invoke-RestMethod -Uri ("http://{0}:{1}/api/meta/config" -f $ip, $apiPort) -TimeoutSec 3
        Write-Host ("   [OK] http://{0}:{1}  -> {2}" -f $ip, $apiPort, $resp.data.platformName) -ForegroundColor Green
    } catch {
        Write-Host ("   [FAIL] http://{0}:{1}  无法访问" -f $ip, $apiPort) -ForegroundColor Yellow
    }
}

Write-Host "=== 防火墙规则 ===" -ForegroundColor Cyan
$ruleNames = @("Fantasy Music Gateway 8080 (LAN)", "Fantasy Music Web Dev 5173 (LAN)")
foreach ($name in $ruleNames) {
    $rule = Get-NetFirewallRule -DisplayName $name -ErrorAction SilentlyContinue
    if ($rule) {
        Write-Host (">> 已存在放行规则：{0}" -f $name) -ForegroundColor Green
    } else {
        Write-Host (">> 尚未添加放行规则：{0}" -f $name) -ForegroundColor Yellow
    }
}
Write-Host "   若手机连不上，请以管理员身份运行 scripts\open-firewall.ps1" -ForegroundColor Yellow

Write-Host ""
Write-Host "手机浏览器访问前端（网页版）：" -ForegroundColor Cyan
foreach ($ip in $ips) {
    Write-Host ("   http://{0}:{1}" -f $ip, $webPort)
}
Write-Host "手机 App 服务器地址（网关）：" -ForegroundColor Cyan
foreach ($ip in $ips) {
    Write-Host ("   http://{0}:{1}" -f $ip, $apiPort)
}
