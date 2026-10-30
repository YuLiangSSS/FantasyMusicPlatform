<#
.SYNOPSIS
    注册「自动重试安装」计划任务，并做一次国内/国际链路探测。

.DESCRIPTION
    本机国际出口被限速时，靠人工反复重试不现实。本脚本注册计划任务：
      - 登录时触发 + 每 15 分钟重复（MultipleInstances=IgnoreNew，不会叠加）
      - 以当前管理员账户、最高权限运行 run-setup-automation.ps1
      - 编排脚本幂等：缺什么补什么、断点续传、装好即快速退出
    网络恢复（尤其夜间国际链路变好）后会自动把 Nacos / WSL2 / Ubuntu / Docker 装完。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\install-autosetup-task.ps1 -SkipProbe
#>
param(
    [string]$TaskName       = 'DSH-EDrive-Setup',
    [string]$AutomationPath = 'C:\Users\Admin\Desktop\MusicPlatform\scripts\run-setup-automation.ps1',
    [string]$LogDir         = 'C:\Users\Admin\Desktop\MusicPlatform\logs',
    [int]$RepeatMinutes     = 15,
    [switch]$SkipProbe
)

$ErrorActionPreference = 'Continue'
$ProgressPreference    = 'SilentlyContinue'
if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Path $LogDir -Force | Out-Null }
$probeLog = Join-Path $LogDir 'net-probe.log'

function Log {
    param([string]$Message, [string]$Level = 'INFO')
    $line = '[{0}][{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    Write-Host $line
    Add-Content -Path $probeLog -Value $line -Encoding UTF8
}

if (-not $SkipProbe) {
    Log '================ 链路探测 ================'
    $targets = [ordered]@{
        'aliyun(国内)'  = 'https://mirrors.aliyun.com/ubuntu/ls-lR.gz'
        'nacos(阿里云)' = 'https://download.nacos.io/nacos-server/nacos-server-2.5.5.zip'
        'ubuntu-cloud' = 'https://cloud-images.ubuntu.com/wsl/releases/24.04/current/SHA256SUMS'
        'wsl-kernel'   = 'https://wslstorestorage.blob.core.windows.net/wslblob/wsl_update_x64.msi'
        'docker-cdn'   = 'https://desktop.docker.com/win/main/amd64/235549/Docker%20Desktop%20Installer.exe'
    }
    foreach ($name in $targets.Keys) {
        $tmp = Join-Path $env:TEMP ("probe-" + [guid]::NewGuid().ToString('N') + '.bin')
        $r = & curl.exe -4 -L --max-time 8 -o $tmp -s -w '%{http_code}|%{speed_download}|%{size_download}' $targets[$name] 2>&1
        $kb = 0
        if ($r -match '\|(\d+)\|(\d+)$') { $kb = [math]::Round([double]$Matches[1] / 1KB, 1) }
        Log ("  {0,-14} {1}  ({2} KB/s)" -f $name, ($r -join ' '), $kb)
        if (Test-Path $tmp) { Remove-Item $tmp -Force -ErrorAction SilentlyContinue }
    }
}

Log '================ 注册自动重试计划任务 ================'
if (-not (Test-Path $AutomationPath)) { Log ("找不到编排脚本：{0}" -f $AutomationPath) 'FAIL'; exit 1 }

$action = New-ScheduledTaskAction -Execute 'powershell.exe' `
    -Argument ('-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File "{0}"' -f $AutomationPath)

$triggerLogon  = New-ScheduledTaskTrigger -AtLogOn
$triggerRepeat = New-ScheduledTaskTrigger -Once -At ((Get-Date).AddMinutes(1)) `
    -RepetitionInterval (New-TimeSpan -Minutes $RepeatMinutes) `
    -RepetitionDuration (New-TimeSpan -Days 30)

$settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
    -StartWhenAvailable -MultipleInstances IgnoreNew -ExecutionTimeLimit (New-TimeSpan -Hours 4)

$principal = New-ScheduledTaskPrincipal -UserId ("{0}\{1}" -f $env:USERDOMAIN, $env:USERNAME) `
    -LogonType Interactive -RunLevel Highest

try {
    Register-ScheduledTask -TaskName $TaskName -Action $action -Trigger @($triggerLogon, $triggerRepeat) `
        -Settings $settings -Principal $principal -Force -ErrorAction Stop | Out-Null
    Log ("  计划任务已注册/更新：{0}（登录时 + 每 {1} 分钟）" -f $TaskName, $RepeatMinutes)
} catch {
    Log ("  注册失败：{0}" -f $_.Exception.Message) 'FAIL'
    Log 'AUTOSETUP_RESULT=FAILED' 'RESULT'
    exit 1
}

try {
    Start-ScheduledTask -TaskName $TaskName -ErrorAction Stop
    Log '  已立即启动一次任务'
} catch {
    Log ("  立即启动失败（不影响后续自动运行）：{0}" -f $_.Exception.Message) 'WARN'
}

Log 'AUTOSETUP_RESULT=SUCCESS' 'RESULT'
exit 0
