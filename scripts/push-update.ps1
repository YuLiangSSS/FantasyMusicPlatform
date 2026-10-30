# 幻乐 Fantasy Music — 一键同步更新到服务器（本机执行）
#
# 做的事：本地构建 → 打包变更物 → 上传 → 服务器端增量覆盖 → 只重启受影响的服务 → 验证
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File scripts\push-update.ps1 -Server 223.4.154.181 -Key .tools\local\ssh\app.pem
#
#   # 只改前端，跳过后端编译
#   scripts\push-update.ps1 -Server <IP> -Key <pem> -SkipBuild
#
#   # 只改后端，跳过前端构建与上传
#   scripts\push-update.ps1 -Server <IP> -Key <pem> -NoWeb
#
#   # 强制覆盖并重启全部服务
#   scripts\push-update.ps1 -Server <IP> -Key <pem> -Force

param(
    [Parameter(Mandatory = $true)][string]$Server,
    [Parameter(Mandatory = $true)][string]$Key,
    [switch]$SkipBuild,
    [switch]$NoWeb,
    [switch]$Force
)

# 注意：原生命令（javac -version、mvn、npm、scp、ssh）都会往 stderr 写内容，
# 在 Stop 模式下 PowerShell 会把 stderr 当成致命错误直接中断脚本，
# 因此这里用 Continue，成败一律靠调用后的 $LASTEXITCODE 显式判断。
$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Step($n, $msg) { Write-Host "`n>> $n $msg" -ForegroundColor Cyan }

# ---------- 0. 环境检查 ----------
if (-not (Test-Path $Key)) { throw "找不到密钥文件：$Key" }

# JDK 21（Maven 编译需要）：不能只看 JAVA_HOME 有没有 javac——
# 机器上常见 JAVA_HOME 指向 JDK 8/17（给别的项目用），那会让 Maven 用错运行时，
# 报 UnsupportedClassVersionError（class file version 61.0 > 52.0）。必须校验主版本 ≥ 21。
function Resolve-Jdk21 {
    $cands = @()
    if ($env:JAVA_HOME) { $cands += $env:JAVA_HOME }
    $cands += @('C:\Program Files\Java\jdk-21', 'D:\IntelliJ IDEA Community Edition 2025.2.6.3\jbr')
    $cands += @(Get-ChildItem 'C:\Program Files\Java\jdk-21*', 'D:\IntelliJ IDEA*\jbr', 'C:\Program Files\Java\jdk-2*' `
            -Directory -ErrorAction SilentlyContinue | Select-Object -ExpandProperty FullName)
    foreach ($dir in $cands) {
        if (-not $dir) { continue }
        $javac = Join-Path $dir "bin\javac.exe"
        if (-not (Test-Path $javac)) { continue }
        # javac -version 往 stderr 输出；用 cmd 包一层，避免 PowerShell 生成错误记录干扰解析
        $out = (& cmd.exe /c "`"$javac`" -version 2>&1" | Out-String).Trim()
        if ($out -match 'javac\s+(\d+)') {
            if ([int]$Matches[1] -ge 21) { return $dir }
        }
    }
    return $null
}

$jdk = Resolve-Jdk21
if (-not $jdk) {
    throw "未找到 JDK 21（当前 JAVA_HOME=$env:JAVA_HOME）。请安装 JDK 21 或把它放到 C:\Program Files\Java\jdk-21"
}
$env:JAVA_HOME = $jdk
Write-Host "   使用 JDK: $jdk" -ForegroundColor DarkCyan

$mvn = if (Test-Path "$root\.tools\bin\apache-maven-3.9.16\bin\mvn.cmd") {
    "$root\.tools\bin\apache-maven-3.9.16\bin\mvn.cmd"
} else { "mvn" }

# ---------- 1. 构建 ----------
if (-not $SkipBuild) {
    Step "1/5" "编译后端（mvn -DskipTests package）"
    Push-Location "$root\backend"
    & $mvn -B -DskipTests package
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) { throw "后端编译失败" }
} else {
    Step "1/5" "跳过后端编译（-SkipBuild）"
}

if (-not $NoWeb) {
    Step "2/5" "构建前端（npm run build）"
    Push-Location "$root\frontend"
    & npm.cmd run build
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) { throw "前端构建失败" }
} else {
    Step "2/5" "跳过前端构建（-NoWeb）"
}

# ---------- 2. 打包变更物 ----------
Step "3/5" "打包更新内容"
$stage = Join-Path $root "dist-deploy\update"
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$stage\jars" | Out-Null

$jarMap = @{
    user    = 'backend\fantasy-user-service\target\fantasy-user-service.jar'
    music   = 'backend\fantasy-music-service\target\fantasy-music-service.jar'
    library = 'backend\fantasy-library-service\target\fantasy-library-service.jar'
    gateway = 'backend\fantasy-gateway\target\fantasy-gateway.jar'
}
foreach ($k in $jarMap.Keys) {
    if (-not (Test-Path $jarMap[$k])) { throw "缺少 $($jarMap[$k])，请先编译后端" }
    Copy-Item $jarMap[$k] (Join-Path $stage "jars\$k.jar") -Force
}

if (-not $NoWeb) {
    if (-not (Test-Path "$root\frontend\dist\index.html")) { throw "缺少 frontend\dist，请先构建前端" }
    New-Item -ItemType Directory -Force -Path "$stage\web" | Out-Null
    Copy-Item "$root\frontend\dist\*" "$stage\web" -Recurse -Force
}

$tarPath = Join-Path $root "dist-deploy\fantasy-update.tar.gz"
if (Test-Path $tarPath) { Remove-Item $tarPath -Force }
Push-Location $stage
& tar.exe -czf $tarPath "jars" @(if (-not $NoWeb) { "web" })
$code = $LASTEXITCODE
Pop-Location
if ($code -ne 0) { throw "打包失败" }

$sizeMb = [math]::Round((Get-Item $tarPath).Length / 1MB, 1)
Write-Host "   更新包：$tarPath（$sizeMb MB）" -ForegroundColor DarkCyan

# ---------- 3. 上传 ----------
Step "4/5" "上传到服务器 $Server"
& scp -i $Key -o StrictHostKeyChecking=no $tarPath "root@${Server}:/root/fantasy-update.tar.gz"
if ($LASTEXITCODE -ne 0) { throw "上传失败" }
& scp -i $Key -o StrictHostKeyChecking=no "$root\deploy\update-server.sh" "root@${Server}:/root/update-server.sh"
if ($LASTEXITCODE -ne 0) { throw "上传更新脚本失败" }

# ---------- 4. 远程应用 ----------
Step "5/5" "服务器端应用更新"
$mode = if ($Force) { "force" } else { "" }
& ssh -i $Key -o StrictHostKeyChecking=no -o ServerAliveInterval=30 "root@$Server" `
    "bash /root/update-server.sh /root/fantasy-update.tar.gz $mode"
if ($LASTEXITCODE -ne 0) { throw "服务器端更新失败，请查看上面的输出" }

Write-Host "`n>> 完成。访问：http://$Server/" -ForegroundColor Green
