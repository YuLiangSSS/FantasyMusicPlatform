# 放行 Windows 防火墙的 8080 端口（手机 App 通过局域网访问后端网关）
# 需要以「管理员身份」运行 PowerShell

$ErrorActionPreference = "Stop"
$ruleName = "Fantasy Music Gateway 8080 (LAN)"

$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator
)
if (-not $isAdmin) {
    Write-Host "!! 需要管理员权限：请右键「Windows PowerShell」→「以管理员身份运行」，再执行本脚本。" -ForegroundColor Red
    Write-Host "   或者手动在「高级安全 Windows Defender 防火墙」中放行 TCP 8080（专用网络）。" -ForegroundColor Yellow
    exit 1
}

$existing = Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue
if ($existing) {
    Write-Host ">> 防火墙规则已存在：$ruleName" -ForegroundColor Yellow
    Set-NetFirewallRule -DisplayName $ruleName -Enabled True -Profile Private, Domain | Out-Null
    Write-Host ">> 已确保规则启用（专用/域网络）" -ForegroundColor Green
} else {
    New-NetFirewallRule -DisplayName $ruleName `
        -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8080 `
        -Profile Private, Domain `
        -Description "幻乐后端网关，供手机 App 局域网访问" | Out-Null
    Write-Host ">> 已添加防火墙规则：TCP 8080（专用/域网络）" -ForegroundColor Green
}

Write-Host ""
Write-Host "本机局域网 IPv4 地址：" -ForegroundColor Cyan
Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } |
    Select-Object InterfaceAlias, IPAddress |
    Format-Table -AutoSize

Write-Host "手机 App 中填写：http://<上面某个 IP>:8080" -ForegroundColor Cyan
