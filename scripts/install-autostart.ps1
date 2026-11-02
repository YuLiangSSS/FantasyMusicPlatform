<#
.SYNOPSIS
    把「开机自动拉起基础设施」装成 Windows 登录自启（只需跑一次）。

.DESCRIPTION
    在「启动」文件夹创建快捷方式，指向 scripts\boot-infra.ps1（隐藏窗口运行）。
    登录后自动：Docker Desktop → MySQL/Redis 容器 → Nacos。

    不需要管理员权限（写的是当前用户的启动文件夹）。

    参数：
      -StartBackend  让开机时顺带用 start-dev.ps1 起四个后端服务（默认只起基础设施）
      -Uninstall     删除自启，恢复成手动启动

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\install-autostart.ps1

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\install-autostart.ps1 -Uninstall
#>
param(
    [switch]$StartBackend,
    [switch]$Uninstall
)

$ErrorActionPreference = 'Stop'

$bootScript = Join-Path $PSScriptRoot 'boot-infra.ps1'
$startupDir = [Environment]::GetFolderPath('Startup')
$lnkPath    = Join-Path $startupDir 'FantasyMusic-Infra.lnk'

if (-not (Test-Path $startupDir)) { throw ("找不到启动文件夹：{0}" -f $startupDir) }

if ($Uninstall) {
    if (Test-Path $lnkPath) {
        Remove-Item $lnkPath -Force
        Write-Host ('已移除自启：{0}' -f $lnkPath) -ForegroundColor Green
    } else {
        Write-Host '没有找到自启项，无需移除' -ForegroundColor Yellow
    }
    exit 0
}

if (-not (Test-Path $bootScript)) { throw ("找不到 {0}" -f $bootScript) }

$arguments = '-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File "{0}"' -f $bootScript
if ($StartBackend) { $arguments += ' -StartBackend' }

$shell = New-Object -ComObject WScript.Shell
$shortcut = $shell.CreateShortcut($lnkPath)
$shortcut.TargetPath       = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
$shortcut.Arguments        = $arguments
$shortcut.WorkingDirectory = (Split-Path -Parent $PSScriptRoot)
$shortcut.WindowStyle      = 7          # 最小化
$shortcut.Description      = '幻乐 Fantasy Music：开机拉起 Docker/MySQL/Redis/Nacos'
$shortcut.Save()

Write-Host ''
Write-Host '>> 已安装开机自启' -ForegroundColor Green
Write-Host ('   快捷方式：{0}' -f $lnkPath)
Write-Host ('   执行内容：scripts\boot-infra.ps1{0}' -f $(if ($StartBackend) { ' -StartBackend' } else { '' }))
Write-Host ('   开机日志：{0}' -f (Join-Path (Split-Path -Parent $PSScriptRoot) 'logs\boot-infra.log'))
Write-Host ''
Write-Host '   立即试跑一次：' -ForegroundColor Cyan
Write-Host '     powershell -ExecutionPolicy Bypass -File scripts\boot-infra.ps1' -ForegroundColor DarkGray
Write-Host '   取消自启：' -ForegroundColor Cyan
Write-Host '     powershell -ExecutionPolicy Bypass -File scripts\install-autostart.ps1 -Uninstall' -ForegroundColor DarkGray
