<#
.SYNOPSIS
    多连接分块下载器（对抗国际 CDN 的「按连接限速」）。

.DESCRIPTION
    很多国际 CDN 对单个 TCP 连接限速（例如 15 KB/s），但允许多个 Range 请求并行。
    本脚本把文件切成 N 块，每块一个 curl 进程并行拉取，再按顺序拼接，
    实测通常能把单连接速度乘以连接数。

    特性：
      - 支持断点续传：每块记录已下载字节，失败只补剩下的 Range
      - 慢连接自动断开重连（--speed-limit / --speed-time）
      - 可选 SHA256 / MD5 校验
      - 服务端不支持 Range 时自动回退到单连接下载器

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\download-multipart.ps1 `
        -Url 'https://desktop.docker.com/win/main/amd64/235549/Docker%20Desktop%20Installer.exe' `
        -Destination 'E:\_install_cache\DockerDesktopInstaller.exe' `
        -Sha256 '5417CEDC1AEB16B488B8084025246B64A5E9DA4D71388F324B107140DFE00699' `
        -Parts 12
#>
param(
    [Parameter(Mandatory = $true)][string]$Url,
    [Parameter(Mandatory = $true)][string]$Destination,
    [string]$Sha256,
    [string]$Md5,
    [int]$Parts = 8,
    [string]$LogDir = 'C:\Users\Admin\Desktop\MusicPlatform\logs',
    [int]$MaxMinutes = 120,
    [int]$StallRounds = 6
)

$ErrorActionPreference = 'Continue'
$ProgressPreference    = 'SilentlyContinue'

if (-not (Test-Path $LogDir)) { New-Item -ItemType Directory -Path $LogDir -Force | Out-Null }
$leaf    = Split-Path $Destination -Leaf
$logFile = Join-Path $LogDir ("multipart-{0}.log" -f ($leaf -replace '[^\w\.\-]', '_'))

function Log {
    param([string]$Message, [string]$Level = 'INFO')
    $line = '[{0}][{1}] {2}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Level, $Message
    Write-Host $line
    Add-Content -Path $logFile -Value $line -Encoding UTF8
}

function Get-FileLen {
    param([string]$Path)
    if (-not (Test-Path $Path)) { return 0 }
    try { $fs = [IO.File]::Open($Path, 'Open', 'Read', 'ReadWrite'); $n = $fs.Length; $fs.Dispose(); return $n }
    catch { return 0 }
}

function Test-Hash {
    param([string]$Path)
    if ($Sha256) {
        $a = (Get-FileHash $Path -Algorithm SHA256).Hash
        if ($a -ne $Sha256) { Log ("  SHA256 不匹配：{0}" -f $a) 'FAIL'; return $false }
        Log '  SHA256 校验通过'
    }
    if ($Md5) {
        $a = (Get-FileHash $Path -Algorithm MD5).Hash
        if ($a -ne $Md5) { Log ("  MD5 不匹配：{0}" -f $a) 'FAIL'; return $false }
        Log '  MD5 校验通过'
    }
    return $true
}

Log '================ 多连接下载开始 ================'
Log ("  URL：{0}" -f $Url)
Log ("  目标：{0}" -f $Destination)

# 已存在且校验通过则直接返回
if (Test-Path $Destination) {
    $size0 = Get-FileLen $Destination
    if ($size0 -gt 0 -and (Test-Hash $Destination)) {
        Log '  目标文件已存在且校验通过，跳过下载'
        Log 'MULTIPART_RESULT=SUCCESS' 'RESULT'
        exit 0
    }
}

# 探测大小与 Range 支持
$remoteSize = -1
$acceptRanges = $false
$head = & curl.exe -sIL --max-time 30 $Url 2>&1
foreach ($line in $head) {
    if ($line -match '^content-length:\s*(\d+)') { $remoteSize = [int64]$Matches[1] }
    if ($line -match '^accept-ranges:\s*bytes') { $acceptRanges = $true }
}
Log ("  远端大小：{0}，HEAD 里的 Accept-Ranges：{1}" -f $remoteSize, $acceptRanges)

# HEAD 里可能没有 accept-ranges（不同 CDN 不一致），用真实 Range 请求再确认一次
if ($remoteSize -gt 0 -and -not $acceptRanges) {
    $probe = & curl.exe -s -o NUL -w '%{http_code}|%{size_download}' -r 0-99 --max-time 20 $Url 2>&1
    $probeText = ($probe -join ' ').Trim()
    Log ("  Range 探测结果：{0}" -f $probeText)
    if ($probeText -match '^206\|') {
        $acceptRanges = $true
        Log '  服务端实际支持 Range（206），启用多连接'
    }
}

if ($remoteSize -le 0 -or -not $acceptRanges) {
    Log '  服务端不支持 Range 或大小未知，回退单连接下载器' 'WARN'
    $fallback = Join-Path $PSScriptRoot 'download-resumable.ps1'
    $fbArgs = @{ Url = $Url; Destination = $Destination; LogDir = $LogDir; MaxMinutes = $MaxMinutes }
    if ($Sha256) { $fbArgs.Sha256 = $Sha256 }
    if ($Md5)    { $fbArgs.Md5 = $Md5 }
    & $fallback @fbArgs
    exit $LASTEXITCODE
}

# 分块计划
$work = "$Destination.mptmp"
if (Test-Path $work) { } else { New-Item -ItemType Directory -Path $work -Force | Out-Null }

$chunkSize = [int64][math]::Ceiling($remoteSize / $Parts)
$ranges = @()
for ($i = 0; $i -lt $Parts; $i++) {
    $start = $i * $chunkSize
    if ($start -ge $remoteSize) { break }
    $end = [math]::Min($start + $chunkSize - 1, $remoteSize - 1)
    $ranges += [pscustomobject]@{
        Index = $i
        Start = [int64]$start
        End   = [int64]$end
        Need  = [int64]($end - $start + 1)
        File  = (Join-Path $work ("part{0:D2}.bin" -f $i))
    }
}
Log ("  分 {0} 块，每块约 {1} MB" -f $ranges.Count, [math]::Round($chunkSize / 1MB, 1))

$deadline = (Get-Date).AddMinutes($MaxMinutes)
$stall    = 0
$round    = 0
$lastDone = -1

while ((Get-Date) -lt $deadline) {
    $round++
    $procs = @()
    $before = 0
    foreach ($r in $ranges) {
        # 防御：块内如果因为意外追加超出应得字节，截断回去（否则拼接会错位）
        $haveRaw = Get-FileLen $r.File
        if ($haveRaw -gt $r.Need) {
            try {
                $fs = [IO.File]::Open($r.File, 'Open', 'ReadWrite', 'ReadWrite')
                $fs.SetLength($r.Need)
                $fs.Dispose()
                Log ("  块 {0} 超出 {1} 字节，已截断" -f $r.Index, ($haveRaw - $r.Need)) 'WARN'
            } catch { }
            $haveRaw = $r.Need
        }

        $before += $haveRaw
        if ($haveRaw -ge $r.Need) { continue }

        $from = $r.Start + $haveRaw
        # 注意：不要用 curl --retry —— 重试会把同一段重复追加到文件末尾，导致拼接错位
        $cmd = 'curl.exe -L -s --connect-timeout 20 --speed-limit 4000 --speed-time 25 -r {0}-{1} "{2}" >> "{3}"' -f $from, $r.End, $Url, $r.File
        $procs += Start-Process -FilePath 'cmd.exe' -ArgumentList '/c', $cmd -WindowStyle Hidden -PassThru
    }

    if ($procs.Count -eq 0) { break }

    Log ("  第 {0} 轮：并行 {1} 连接，累计 {2} / {3} MB" -f $round, $procs.Count, [math]::Round($before / 1MB, 1), [math]::Round($remoteSize / 1MB, 1))

    foreach ($p in $procs) { try { $p.WaitForExit() } catch { } }

    $after = 0
    foreach ($r in $ranges) { $after += (Get-FileLen $r.File) }
    $growthKb = [math]::Round(($after - $before) / 1KB, 0)
    Log ("  本轮新增 {0} KB，累计 {1} MB" -f $growthKb, [math]::Round($after / 1MB, 1))

    if ($after -le $before) {
        $stall++
        Log ("  无进展（连续 {0}/{1} 轮）" -f $stall, $StallRounds) 'WARN'
        if ($stall -ge $StallRounds) { break }
        Start-Sleep -Seconds 8
    } else {
        $stall = 0
    }
}
# 检查完整性
$totalHave = 0
$complete  = $true
foreach ($r in $ranges) {
    $have = Get-FileLen $r.File
    $totalHave += $have
    if ($have -lt $r.Need) { $complete = $false; Log ("  块 {0} 未完成：{1}/{2} 字节" -f $r.Index, $have, $r.Need) 'WARN' }
}

if (-not $complete) {
    Log ("  下载未完成（{0} / {1} MB），保留分块文件供下次续传" -f [math]::Round($totalHave / 1MB, 1), [math]::Round($remoteSize / 1MB, 1)) 'FAIL'
    Log 'MULTIPART_RESULT=FAILED' 'RESULT'
    exit 1
}

# 拼接
Log '  分块下载完成，开始拼接 ...'
$partsPart = "$Destination.building"
if (Test-Path $partsPart) { Remove-Item $partsPart -Force }
$list = ($ranges | ForEach-Object { '"' + $_.File + '"' }) -join '+'
& cmd.exe /c ('copy /b {0} "{1}" >nul' -f $list, $partsPart)
if (-not (Test-Path $partsPart)) { Log '  拼接失败' 'FAIL'; Log 'MULTIPART_RESULT=FAILED' 'RESULT'; exit 1 }

$finalLen = Get-FileLen $partsPart
Log ("  拼接结果：{0} MB（期望 {1} MB）" -f [math]::Round($finalLen / 1MB, 1), [math]::Round($remoteSize / 1MB, 1))
if ($finalLen -ne $remoteSize) {
    Log '  拼接后大小不符，保留分块文件' 'FAIL'
    Log 'MULTIPART_RESULT=FAILED' 'RESULT'
    exit 1
}

if (Test-Path $Destination) { Remove-Item $Destination -Force }
Move-Item -Path $partsPart -Destination $Destination -Force

if (-not (Test-Hash $Destination)) {
    Log 'MULTIPART_RESULT=FAILED' 'RESULT'
    exit 1
}

Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
Log ("  完成：{0}" -f $Destination)
Log '================ 多连接下载完成 ================'
Log 'MULTIPART_RESULT=SUCCESS' 'RESULT'
exit 0
