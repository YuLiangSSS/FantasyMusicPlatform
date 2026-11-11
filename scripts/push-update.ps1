# 幻乐 Fantasy Music — 一键同步更新到服务器（本机执行）
#
# 做的事：本地构建 → 打包变更物 → 上传 → 服务器端增量覆盖 → 只重启受影响的服务 → 验证
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File scripts\push-update.ps1 -Server 101.37.173.194 -Key .tools\local\ssh\_fantasy-deploy.pem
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
    [switch]$Force,
    # 发版前检查：工作区有未提交改动时默认拒绝（用这个开关绕过）
    [switch]$AllowDirty,
    # 跳过所有 Git 检查（例如在临时目录里发版）
    [switch]$SkipGitCheck,
    # 跳过数据库结构迁移（默认会在重启服务前自动执行 database\migrations 里的待执行脚本）
    [switch]$SkipMigrations
)

# 注意：原生命令（javac -version、mvn、npm、scp、ssh）都会往 stderr 写内容，
# 在 Stop 模式下 PowerShell 会把 stderr 当成致命错误直接中断脚本，
# 因此这里用 Continue，成败一律靠调用后的 $LASTEXITCODE 显式判断。
$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# SSH 公共参数：主机密钥记录放在项目内（不带进版本库），
# 这样机器重装 / 公网 IP 被回收时不会触发吓人的 MITM 警告，也便于定位问题。
$knownHosts = Join-Path $root ".tools\local\ssh\known_hosts"
New-Item -ItemType Directory -Force -Path (Split-Path $knownHosts) | Out-Null
$sshCommon = @('-o', 'StrictHostKeyChecking=accept-new', '-o', "UserKnownHostsFile=$knownHosts", '-o', 'ConnectTimeout=15', '-o', 'BatchMode=yes')

function Write-AuthHint {
    Write-Host "  ! 认证失败。常见原因：" -ForegroundColor Yellow
    Write-Host "    1) 服务器被重装/更换：authorized_keys 里没有这把公钥了" -ForegroundColor DarkGray
    Write-Host "    2) 公网 IP 被回收分给了别人（控制台确认实例与 IP 是否还是你的）" -ForegroundColor DarkGray
    Write-Host "    3) 密钥路径不对：$Key" -ForegroundColor DarkGray
}

function Step($n, $msg) { Write-Host "`n>> $n $msg" -ForegroundColor Cyan }

# ---------- 0. 环境检查 ----------
if (-not (Test-Path $Key)) { throw "找不到密钥文件：$Key" }

# ---------- 0.1 发版前 Git 检查 ----------
# 目的：保证「线上跑的产物」能对应到仓库里的某个明确提交，
# 避免把别人未合并的改动、或自己没提交的半成品推上生产。
$gitCommit = "unknown"
$gitBranch = "unknown"
$gitDirty = $false
if (-not $SkipGitCheck -and (Test-Path (Join-Path $root ".git"))) {
    $gitCommit = (& git -C $root rev-parse --short HEAD 2>&1 | Out-String).Trim()
    $gitBranch = (& git -C $root rev-parse --abbrev-ref HEAD 2>&1 | Out-String).Trim()
    $porcelain = (& git -C $root status --porcelain 2>&1 | Out-String).Trim()
    $gitDirty = [bool]$porcelain

    Write-Host "   分支: $gitBranch   提交: $gitCommit" -ForegroundColor DarkCyan

    if ($gitDirty) {
        Write-Host "   工作区存在未提交改动：" -ForegroundColor Yellow
        $porcelain -split "`n" | Select-Object -First 10 | ForEach-Object { Write-Host "     $_" -ForegroundColor DarkGray }
        if (-not $AllowDirty) {
            throw "工作区不干净，拒绝发版（避免把半成品推上生产）。提交后再试，或加 -AllowDirty 强制发版。"
        }
        Write-Host "   -> 已指定 -AllowDirty，继续发版（线上将与仓库提交不一致）" -ForegroundColor Yellow
    }

    # 与上游比较：落后就要求先 pull，避免用旧代码覆盖别人的修复
    $upstream = (& git -C $root rev-parse --abbrev-ref '@{u}' 2>&1 | Out-String).Trim()
    if ($LASTEXITCODE -eq 0 -and $upstream -and $upstream -notmatch 'fatal') {
        $behind = (& git -C $root rev-list --count "HEAD..@{u}" 2>&1 | Out-String).Trim()
        if ($behind -match '^\d+$' -and [int]$behind -gt 0) {
            throw "当前分支落后 $upstream $behind 个提交，请先 git pull 再发版（否则会用旧代码覆盖别人的修复）。"
        }
        $ahead = (& git -C $root rev-list --count "@{u}..HEAD" 2>&1 | Out-String).Trim()
        if ($ahead -match '^\d+$' -and [int]$ahead -gt 0) {
            Write-Host "   注意：本地领先上游 $ahead 个提交（这些提交还没推送到远端）" -ForegroundColor Yellow
        }
    }
} else {
    Write-Host "   跳过 Git 检查" -ForegroundColor DarkYellow
}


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
    # 本地还在跑的服务会锁住 backend\*\target\*.jar，Maven 的 repackage 阶段就会报
    # "Unable to rename 'xxx.jar' to 'xxx.jar.original'"。提前拦下比让人去猜 Maven 报错好得多。
    $busy = @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction SilentlyContinue |
            Where-Object { $_.CommandLine -match 'fantasy-(gateway|user-service|music-service|library-service)' })
    if ($busy.Count -gt 0) {
        $names = ($busy | ForEach-Object {
                if ($_.CommandLine -match 'fantasy-(gateway|user-service|music-service|library-service)') { $Matches[1] }
            } | Sort-Object -Unique) -join ', '
        throw ("本地还有服务在运行（$names），它们锁住了 backend\target 下的 jar，Maven 无法重新打包。`n" +
            "  先停掉再发版：powershell -ExecutionPolicy Bypass -File scripts\stop-backend.ps1`n" +
            "  或在 IDEA 里停止对应的运行配置；只想跳过编译可用 -SkipBuild（需确保 jar 已是最新）。")
    }

    Step "1/6" "编译后端（mvn -DskipTests package）"
    Push-Location "$root\backend"
    & $mvn -B -DskipTests package
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) { throw "后端编译失败" }
} else {
    Step "1/6" "跳过后端编译（-SkipBuild）"
}

if (-not $NoWeb) {
    Step "2/6" "构建前端（npm run build）"
    Push-Location "$root\frontend"
    & npm.cmd run build
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) { throw "前端构建失败" }
} else {
    Step "2/6" "跳过前端构建（-NoWeb）"
}

# ---------- 2. 打包变更物 ----------
Step "3/6" "打包更新内容"
$stage = Join-Path $root "dist-deploy\update"
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$stage\jars" | Out-Null

$jarMap = @{
    user    = 'backend\fantasy-user-service\target\fantasy-user-service.jar'
    music   = 'backend\fantasy-music-service\target\fantasy-music-service.jar'
    library = 'backend\fantasy-library-service\target\fantasy-library-service.jar'
    gateway = 'backend\fantasy-gateway\target\fantasy-gateway.jar'
    ai      = 'backend\fantasy-ai-service\target\fantasy-ai-service.jar'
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

# 数据库迁移脚本一起带上：服务器会在「重启服务之前」按顺序执行未执行的迁移，
# 否则新代码读新字段时会报 Unknown column，接口直接 500。
New-Item -ItemType Directory -Force -Path "$stage\migrations" | Out-Null
$migrationFiles = @(Get-ChildItem "$root\database\migrations" -Filter *.sql -ErrorAction SilentlyContinue)
foreach ($m in $migrationFiles) {
    Copy-Item $m.FullName (Join-Path "$stage\migrations" $m.Name) -Force
}
Write-Host "   数据库迁移脚本：$($migrationFiles.Count) 个$(if ($SkipMigrations) { '（本次跳过执行）' } else { '' })" -ForegroundColor DarkCyan

$tarPath = Join-Path $root "dist-deploy\fantasy-update.tar.gz"
if (Test-Path $tarPath) { Remove-Item $tarPath -Force }
Push-Location $stage
& tar.exe -czf $tarPath "jars" "migrations" @(if (-not $NoWeb) { "web" })
$code = $LASTEXITCODE
Pop-Location
if ($code -ne 0) { throw "打包失败" }

$sizeMb = [math]::Round((Get-Item $tarPath).Length / 1MB, 1)
Write-Host "   更新包：$tarPath（$sizeMb MB）" -ForegroundColor DarkCyan

# ---------- 3. 上传 ----------
Step "4/6" "上传到服务器 $Server"
& scp -i $Key @sshCommon $tarPath "root@${Server}:/root/fantasy-update.tar.gz"
if ($LASTEXITCODE -ne 0) { Write-AuthHint; throw "上传失败" }
& scp -i $Key @sshCommon "$root\deploy\update-server.sh" "root@${Server}:/root/update-server.sh"
if ($LASTEXITCODE -ne 0) { Write-AuthHint; throw "上传更新脚本失败" }
& scp -i $Key @sshCommon "$root\deploy\apply-migrations.sh" "root@${Server}:/root/apply-migrations.sh"
if ($LASTEXITCODE -ne 0) { Write-AuthHint; throw "上传数据库迁移脚本失败" }

# ---------- 4. 远程应用 ----------
Step "5/6" "服务器端应用更新"
$mode = if ($Force) { "force" } else { "" }
$env:SKIP_MIGRATIONS = if ($SkipMigrations) { "1" } else { "0" }
& ssh -i $Key @sshCommon -o ServerAliveInterval=30 "root@$Server" `
    "SKIP_MIGRATIONS=$($env:SKIP_MIGRATIONS) bash /root/update-server.sh /root/fantasy-update.tar.gz $mode"
if ($LASTEXITCODE -ne 0) { Write-AuthHint; throw "服务器端更新失败，请查看上面的输出" }

# ---------- 5. 记录本次发版信息 ----------
Step "6/6" "记录发版信息到服务器 /opt/fantasy/VERSION"
$stamp = (Get-Date).ToString('yyyy-MM-dd HH:mm:ss')
$versionText = @(
    "commit=$gitCommit"
    "branch=$gitBranch"
    "dirty=$gitDirty"
    "deployed_at=$stamp"
    "deployed_by=$env:USERNAME"
) -join "`n"
$b64 = [Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($versionText))
& ssh -i $Key @sshCommon "root@$Server" "echo '$b64' | base64 -d > /opt/fantasy/VERSION"
if ($LASTEXITCODE -eq 0) {
    Write-Host "   commit=$gitCommit  branch=$gitBranch  time=$stamp" -ForegroundColor DarkCyan
} else {
    Write-Host "   写入 VERSION 失败（不影响本次部署）" -ForegroundColor Yellow
}

Write-Host "`n>> 完成。访问：http://$Server/" -ForegroundColor Green
Write-Host "   线上版本：$gitBranch @ $gitCommit$(if ($gitDirty) { '（工作区有未提交改动）' } else { '' })" -ForegroundColor DarkCyan
