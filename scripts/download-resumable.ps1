<#
.SYNOPSIS
    通用断点续传下载器（curl -C - 续传 + 卡住自动重连）。

.DESCRIPTION
    专治国内访问 Docker CDN / GitHub 被限速、掉线的情况：
      - 断点续传：中断后重跑会从已有 .part 继续
      - 自动重连：低于 20KB/s 持续 30 秒就断开重连，通常能换到更快的边缘节点
      - 完成后可选 SHA256/MD5 校验

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\download-resumable.ps1 `
        -Url 'https://desktop.docker.com/win/main/amd64/235549/Docker%20Desktop%20Installer.exe' `
        -Destination 'E:\_install_cache\DockerDesktopInstaller.exe' `
        -Sha256 '5417CEDC1AEB16B488B8084025246B64A5E9DA4D71388F324B107140DFE00699'
#>
param(
    [Parameter(Mandatory = $true)][string]$Url,
    [Parameter(Mandatory = $true)][string]$Destination,
    [string]$Sha256,
    [string]$Md5,
    [string]$LogDir = 'C:\Users\Admin\Desktop\MusicPlatform\logs',
    [int]$MaxMinutes = 240,
    [int]$StallRounds = 8,
    [int]$MinBytes = 1048576
)

$ErrorActionPreference = 'Continue'
$ProgressPreference    = 'SilentlyContinue'

if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Path $LogDir -Force | Out-Null }
$name    = Split-Path $Destination -Leaf
$logFile = Join-Path $LogDir ("download-{0}.log" -f ($name -replace '[^\w\.\-]', '_'))

function Log {
    param([string]$Message, [string]$Level = 'INFO')
    $line = '[{0}][{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    Write-Host $line
    Add-Content -Path $logFile -Value $line -Encoding UTF8
}

function Get-RemoteSize {
    param([string]$TargetUrl)
    try {
        $head = & curl.exe -sIL --max-time 30 $TargetUrl 2>&1
        $lenLine = $head | Where-Object { $_ -match '^content-length:\s*(\d+)' } | Select-Object -Last 1
        if ($lenLine -match '^content-length:\s*(\d+)') { return [int64]$Matches[1] }
    } catch { }
    return -1
}

$part = "$Destination.part"
$destDir = Split-Path $Destination -Parent
if (-not (Test-Path $destDir)) { New-Item -ItemType Directory -Path $destDir -Force | Out-Null }

Log ("================ 下载开始：{0} ================" -f $name)

if (Test-Path $Destination) {
    $ok = $true
    if ($Sha256) { $ok = ((Get-FileHash $Destination -Algorithm SHA256).Hash -eq $Sha256) }
    if ($Md5)    { $ok = $ok -and ((Get-FileHash $Destination -Algorithm MD5).Hash -eq $Md5) }
    if ($ok -and ((Get-Item $Destination).Length -ge $MinBytes)) {
        Log '  目标文件已存在且校验通过，跳过下载'
        Log 'DOWNLOAD_RESULT=SUCCESS' 'RESULT'
        exit 0
    }
    Log '  已存在的文件不合法，删除重下' 'WARN'
    Remove-Item $Destination -Force
}

$remoteSize = Get-RemoteSize -TargetUrl $Url
if ($remoteSize -gt 0) { Log ("  远端大小：{0} MB" -f [math]::Round($remoteSize / 1MB, 1)) }
else { Log '  未能获取远端大小，将一直重试到 curl 正常结束' 'WARN' }

$deadline = (Get-Date).AddMinutes($MaxMinutes)
$stall    = 0
$round    = 0
$started  = Get-Date

while ((Get-Date) -lt $deadline) {
    $round++
    $sizeBefore = if (Test-Path $part) { (Get-Item $part).Length } else { 0 }
    if ($remoteSize -gt 0 -and $sizeBefore -ge $remoteSize) { break }

    Log ("  第 {0} 轮续传，已有 {1} MB" -f $round, [math]::Round($sizeBefore / 1MB, 1))

    & curl.exe -L -C - --retry 3 --retry-delay 2 --connect-timeout 20 `
        --speed-limit 20000 --speed-time 30 -o $part $Url 2>&1 |
        ForEach-Object { Add-Content -Path $logFile -Value ('    curl: ' + $_) -Encoding UTF8 }
    $code = $LASTEXITCODE

    $sizeAfter = if (Test-Path $part) { (Get-Item $part).Length } else { 0 }
    $minutes   = [math]::Round(((Get-Date) - $started).TotalMinutes, 1)
    Log ("  curl exit={0}，本轮 +{1} MB，累计 {2} MB，耗时 {3} 分钟" -f `
        $code, [math]::Round(($sizeAfter - $sizeBefore) / 1MB, 1), [math]::Round($sizeAfter / 1MB, 1), $minutes)

    if ($remoteSize -gt 0 -and $sizeAfter -ge $remoteSize) { break }

    if ($sizeAfter -le $sizeBefore) {
        $stall++
        Log ("  本轮无进展（连续 {0}/{1}）" -f $stall, $StallRounds) 'WARN'
        if ($stall -ge $StallRounds) {
            Log '  连续多轮无进展，放弃。网络恢复后重跑本脚本可继续续传。' 'FAIL'
            Log 'DOWNLOAD_RESULT=FAILED' 'RESULT'
            exit 1
        }
        Start-Sleep -Seconds 10
    } else {
        $stall = 0
        Start-Sleep -Seconds 2
    }
}

if (-not (Test-Path $part) -or ((Get-Item $part).Length -lt $MinBytes)) {
    Log '  下载未完成（文件不存在或过小）' 'FAIL'
    Log 'DOWNLOAD_RESULT=FAILED' 'RESULT'
    exit 1
}

if (Test-Path $Destination) { Remove-Item $Destination -Force }
Move-Item -Path $part -Destination $Destination -Force
Log ("  已落地：{0}（{1} MB）" -f $Destination, [math]::Round((Get-Item $Destination).Length / 1MB, 1))

if ($Sha256) {
    $actual = (Get-FileHash $Destination -Algorithm SHA256).Hash
    if ($actual -ne $Sha256) {
        Log ("  SHA256 不匹配：期望 {0} 实际 {1}" -f $Sha256, $actual) 'FAIL'
        Log '  删除坏文件，避免被当成有效安装包使用' 'WARN'
        Remove-Item $Destination -Force -ErrorAction SilentlyContinue
        Log 'DOWNLOAD_RESULT=FAILED' 'RESULT'
        exit 1
    }
    Log '  SHA256 校验通过'
}
if ($Md5) {
    $actual = (Get-FileHash $Destination -Algorithm MD5).Hash
    if ($actual -ne $Md5) {
        Log ("  MD5 不匹配：期望 {0} 实际 {1}" -f $Md5, $actual) 'FAIL'
        Log 'DOWNLOAD_RESULT=FAILED' 'RESULT'
        exit 1
    }
    Log '  MD5 校验通过'
}

Log ("================ 下载完成：{0} ================" -f $name)
Log 'DOWNLOAD_RESULT=SUCCESS' 'RESULT'
exit 0
