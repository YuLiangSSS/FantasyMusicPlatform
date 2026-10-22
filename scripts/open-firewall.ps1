# 放行 Windows 防火墙端口（手机通过局域网访问前端开发服务器 / 后端网关）
# 需要以「管理员身份」运行 PowerShell

$ErrorActionPreference = "Stop"

$targets = @(
    @{ Port = 8080; Name = "Fantasy Music Gateway 8080 (LAN)"; Desc = "幻乐后端网关，供手机 App 通过局域网访问" },
    @{ Port = 5173; Name = "Fantasy Music Web Dev 5173 (LAN)"; Desc = "幻乐前端 Vite 开发服务器，供手机浏览器调试" }
)

$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator
)
if (-not $isAdmin) {
    Write-Host "!! 需要管理员权限：请右键「Windows PowerShell」→「以管理员身份运行」，再执行本脚本。" -ForegroundColor Red
    Write-Host "   或者手动在「高级安全 Windows Defender 防火墙」中放行 TCP 8080 / 5173（专用网络）。" -ForegroundColor Yellow
    exit 1
}

foreach ($target in $targets) {
    $existing = Get-NetFirewallRule -DisplayName $target.Name -ErrorAction SilentlyContinue
    if ($existing) {
        Set-NetFirewallRule -DisplayName $target.Name -Enabled True -Profile Private, Domain | Out-Null
        Write-Host (">> 规则已存在并启用：{0}（TCP {1}）" -f $target.Name, $target.Port) -ForegroundColor Yellow
    } else {
        New-NetFirewallRule -DisplayName $target.Name `
            -Direction Inbound -Action Allow -Protocol TCP -LocalPort $target.Port `
            -Profile Private, Domain `
            -Description $target.Desc | Out-Null
        Write-Host (">> 已添加防火墙规则：TCP {0}（专用/域网络）" -f $target.Port) -ForegroundColor Green
    }
}

Write-Host ""
Write-Host "本机局域网 IPv4 地址：" -ForegroundColor Cyan
Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } |
    Select-Object InterfaceAlias, IPAddress |
    Format-Table -AutoSize

Write-Host "手机浏览器打开前端：http://<上面 Wi-Fi（WLAN）的 IP>:5173" -ForegroundColor Cyan
Write-Host "手机 App 中填写网关：http://<上面 Wi-Fi（WLAN）的 IP>:8080" -ForegroundColor Cyan
Write-Host "提示：若手机仍连不上，请把当前 Wi-Fi 网络类型设为「专用网络」，并确认路由器未开启 AP 隔离。" -ForegroundColor Yellow
