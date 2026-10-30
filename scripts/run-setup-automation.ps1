<#
.SYNOPSIS
    总编排脚本：由计划任务周期性调用，缺什么补什么（幂等、可断点续传）。

.DESCRIPTION
    执行顺序：
      1. Nacos 未安装 → 跑 phase1 -SkipDockerDownload（下载 Nacos 包并解压到 E:\nacos）
      2. 跑 phase2（WSL2 内核 / 导入 Ubuntu 24.04 / 安装 Docker Desktop / 启动并验证）
    国际链路被限速时，单次运行可能只推进一部分；下次 tick 会从断点继续。
    用 E:\_install_cache\.automation.lock 做并发保护，避免多个实例同时下载。

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\run-setup-automation.ps1
#>
param(
    [string]$CacheRoot = 'E:\_install_cache',
    [string]$LogDir    = 'C:\Users\Admin\Desktop\MusicPlatform\logs',
    [string]$NacosRoot = 'E:\nacos',
    [int]$LockMinutes  = 15
)

$ErrorActionPreference = 'Continue'
$ProgressPreference    = 'SilentlyContinue'

if (-not (Test-Path $LogDir))   { New-Item -ItemType Directory -Path $LogDir   -Force | Out-Null }
if (-not (Test-Path $CacheRoot)) { New-Item -ItemType Directory -Path $CacheRoot -Force | Out-Null }

$autoLog = Join-Path $LogDir 'automation.log'
function Log {
    param([string]$Message, [string]$Level = 'INFO')
    $line = '[{0}][{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    Write-Host $line
    Add-Content -Path $autoLog -Value $line -Encoding UTF8
}

# ---------------------------------------------------------------- 并发保护
$lockFile = Join-Path $CacheRoot '.automation.lock'
if (Test-Path $lockFile) {
    $age = (Get-Date) - (Get-Item $lockFile).LastWriteTime
    if ($age.TotalMinutes -lt $LockMinutes) {
        Log ("已有实例在运行（锁于 {0} 分钟前创建），本次跳过" -f [math]::Round($age.TotalMinutes, 1))
        exit 0
    }
    Log '发现过期锁，清理后继续' 'WARN'
    Remove-Item $lockFile -Force -ErrorAction SilentlyContinue
}
Set-Content -Path $lockFile -Value (Get-Date -Format 'o') -Encoding UTF8

try {
    Log '================ 自动安装编排开始 ================'

    # ------------------------------------------------------------ 1. Nacos / Docker 安装包
    $nacosJar        = Join-Path $NacosRoot 'target\nacos-server.jar'
    $dockerInstaller = Join-Path $CacheRoot 'DockerDesktopInstaller.exe'
    $phase1          = Join-Path $PSScriptRoot 'setup-e-drive-phase1.ps1'

    if (-not (Test-Path $nacosJar)) {
        Log 'Nacos 未安装完成，执行 phase1（本轮不下载 Docker，优先保证 Nacos）...'
        & $phase1 -CacheRoot $CacheRoot -LogDir $LogDir -NacosRoot $NacosRoot -SkipDockerDownload
        Log ("phase1 exit={0}" -f $LASTEXITCODE)
    } elseif (-not (Test-Path $dockerInstaller)) {
        Log 'Nacos 已就绪，本轮 phase1 只负责续传 Docker Desktop 安装器（60 分钟上限）...'
        & $phase1 -CacheRoot $CacheRoot -LogDir $LogDir -NacosRoot $NacosRoot -DockerDownloadMinutes 60
        Log ("phase1(docker) exit={0}" -f $LASTEXITCODE)
    } else {
        Log 'Nacos 与 Docker 安装包均已就绪，跳过 phase1'
    }

    # ------------------------------------------------------------ 1.5 启动并健康检查 Nacos
    if (Test-Path $nacosJar) {
        $listening = Get-NetTCPConnection -LocalPort 8848 -State Listen -ErrorAction SilentlyContinue
        if ($listening) {
            Log 'Nacos 已在监听 8848'
        } else {
            $startScript = Join-Path $NacosRoot 'start-nacos.ps1'
            if (Test-Path $startScript) {
                Log '启动 Nacos 并做健康检查 ...'
                Start-Process -FilePath 'powershell.exe' `
                    -ArgumentList @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $startScript) `
                    -WindowStyle Hidden | Out-Null
                $nacosOk = $false
                for ($i = 0; $i -lt 45; $i++) {
                    Start-Sleep -Seconds 2
                    try {
                        $r = Invoke-RestMethod -Uri 'http://127.0.0.1:8848/nacos/v1/console/health/readiness' -TimeoutSec 3
                        if ($r -eq 'OK') { $nacosOk = $true; break }
                    } catch { }
                }
                if ($nacosOk) {
                    Log '  Nacos 健康检查：OK（http://127.0.0.1:8848/nacos，nacos/nacos）'
                } else {
                    Log '  Nacos 90 秒内未就绪，可能还在启动或 JDK 不兼容，详见 E:\nacos\logs\start.out' 'WARN'
                }
            }
        }
    }

    # ------------------------------------------------------------ 2. WSL/Ubuntu/Docker
    Log '执行 phase2（WSL2 / Ubuntu / Docker Desktop）...'
    $phase2 = Join-Path $PSScriptRoot 'setup-e-drive-phase2.ps1'
    & $phase2 -CacheRoot $CacheRoot -LogDir $LogDir
    Log ("phase2 exit={0}" -f $LASTEXITCODE)

    # ------------------------------------------------------------ 3. 项目本地部署（一次性）
    $deployMarker = Join-Path $CacheRoot '.project-deploy.done'
    if (-not (Test-Path $deployMarker)) {
        $deployScript = Join-Path $PSScriptRoot 'deploy-project-local.ps1'
        if (Test-Path $deployScript) {
            Log '项目本地部署未完成，执行 deploy-project-local.ps1 ...'
            & $deployScript
            Log ("deploy exit={0}" -f $LASTEXITCODE)
        }
    }

    Log '================ 自动安装编排结束 ================'
} finally {
    Remove-Item $lockFile -Force -ErrorAction SilentlyContinue
}
