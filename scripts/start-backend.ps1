# 启动幻乐后端微服务
# 默认启动全部 4 个服务（需要 Nacos 已就绪，见 start-infra.ps1）
# 开发时可指定服务与 dev profile（不依赖 Nacos）：-Services user,library -Profile dev
param(
    [switch]$Rebuild,
    [switch]$SkipWait,
    [string[]]$Services = @('user', 'music', 'library', 'gateway'),
    [string]$Profile = ''
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root "backend"
$logs = Join-Path $root "logs"
New-Item -ItemType Directory -Force -Path $logs | Out-Null

# 可选：加载本机 AI 配置（.tools\ai-env.txt 已 gitignore，每行 KEY=VALUE，可设置 AI_BASE_URL / AI_MODEL / AI_STT_*）
$aiEnv = Join-Path $root '.tools\ai-env.txt'
if (Test-Path $aiEnv) {
    Get-Content $aiEnv -Encoding UTF8 | ForEach-Object {
        $line = $_.Trim()
        if ($line -and -not $line.StartsWith('#')) {
            $idx = $line.IndexOf('=')
            if ($idx -gt 0) {
                $name = $line.Substring(0, $idx).Trim()
                $value = $line.Substring($idx + 1).Trim()
                if ($name) { [Environment]::SetEnvironmentVariable($name, $value, 'Process') }
            }
        }
    }
    Write-Host '>> 已加载本机 AI 配置 .tools\ai-env.txt' -ForegroundColor DarkGray
}

# 选择一个 21 及以上的 JDK：依次看 JAVA_HOME、项目内 .tools\jdk*、PATH、~\.jdks。
# 机器上常同时装着 JDK 8/17（给别的项目用），直接调用 java 会拿到低版本，
# 导致 UnsupportedClassVersionError（jar 是 release 21 编译的）。
function Resolve-FantasyJava {
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME "bin\java.exe") }
    # 项目自带的免安装 JDK（.tools/ 已在 .gitignore 中，换机器时不用改系统 JAVA_HOME）
    $candidates += @(Get-ChildItem -Path (Join-Path $root ".tools") -Directory -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -like "jdk*" } | Sort-Object Name -Descending |
        ForEach-Object { Join-Path $_.FullName "bin\java.exe" })
    # PATH 上的 java（解析成绝对路径，后面要据此推导 JAVA_HOME）
    $pathJava = Get-Command java -ErrorAction SilentlyContinue
    if ($pathJava) { $candidates += $pathJava.Source }
    # IntelliJ 下载的 JDK 缓存
    $candidates += @(Get-ChildItem -Path (Join-Path $env:USERPROFILE ".jdks") -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName "bin\java.exe" })

    $seen = @()
    $tried = @()
    foreach ($exe in $candidates) {
        if (-not $exe -or -not (Test-Path $exe)) { continue }
        if ($tried -contains $exe) { continue }
        $tried += $exe
        $prev = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        try { $out = (& $exe -version 2>&1 | Out-String) } catch { $out = "" } finally { $ErrorActionPreference = $prev }
        if ($out -match 'version "(\d+)(?:\.(\d+))?') {
            $major = [int]$Matches[1]
            if ($major -eq 1 -and $Matches[2]) { $major = [int]$Matches[2] }
            $seen += "$exe = $major"
            if ($major -ge 21) { return $exe }
        }
    }
    throw ("未找到 JDK 21+，后端 jar 是 release 21 编译的。已检测到：" + ($seen -join "；") +
        "。请把 JDK 21 解压到 .tools\jdk21，或把 JAVA_HOME 指向 JDK 21。")
}

# 编译用 Maven：优先项目内 .tools\apache-maven-*，其次 MAVEN_HOME / PATH，最后退回 ~/.m2 里 mvnw 下过的发行版。
function Resolve-FantasyMaven {
    $candidates = @()
    $candidates += @(Get-ChildItem -Path (Join-Path $root ".tools") -Directory -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -like "apache-maven*" } | Sort-Object Name -Descending |
        ForEach-Object { Join-Path $_.FullName "bin\mvn.cmd" })
    if ($env:MAVEN_HOME) { $candidates += (Join-Path $env:MAVEN_HOME "bin\mvn.cmd") }
    $pathMvn = Get-Command mvn -ErrorAction SilentlyContinue
    if ($pathMvn) { $candidates += $pathMvn.Source }
    $candidates += @(Get-ChildItem -Path (Join-Path $env:USERPROFILE ".m2\wrapper\dists") -Directory -ErrorAction SilentlyContinue |
        ForEach-Object { Get-ChildItem -Path $_.FullName -Directory -ErrorAction SilentlyContinue } |
        ForEach-Object { Get-ChildItem -Path $_.FullName -Directory -Filter "apache-maven-*" -ErrorAction SilentlyContinue } |
        Sort-Object Name -Descending | ForEach-Object { Join-Path $_.FullName "bin\mvn.cmd" })

    foreach ($exe in $candidates) {
        if ($exe -and (Test-Path $exe)) { return $exe }
    }
    throw "未找到 Maven。请把 Maven 解压到 .tools\apache-maven-3.9.x，或把 mvn 加入 PATH。"
}

$javaExe = Resolve-FantasyJava
# 供 Maven 使用：mvn.cmd 依赖 JAVA_HOME 找 javac
$env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $javaExe)
Write-Host ">> 使用 Java: $javaExe" -ForegroundColor DarkCyan

# 本地密钥：优先环境变量，其次 .tools 下持久化的随机值（首次运行自动生成）。
# 仓库里曾经写死的示例密钥已随代码公开，任何人拿到都能伪造登录态和网关身份头，
# 所以后端现在缺失密钥会直接启动失败（见 JwtUtil / UserContextFilter / AuthGlobalFilter）。
function Resolve-FantasySecret([string]$EnvName, [string]$FileName, [int]$MinLength) {
    $fromEnv = [Environment]::GetEnvironmentVariable($EnvName)
    if ($fromEnv -and $fromEnv.Trim().Length -ge $MinLength) {
        return @{ Value = $fromEnv.Trim(); Source = "环境变量 $EnvName" }
    }
    $path = Join-Path $root (Join-Path ".tools" $FileName)
    if (Test-Path $path) {
        $saved = (Get-Content $path -Raw).Trim()
        if ($saved.Length -ge $MinLength) {
            return @{ Value = $saved; Source = ".tools\$FileName" }
        }
    }
    $bytes = New-Object byte[] 48
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    $value = [Convert]::ToBase64String($bytes)
    New-Item -ItemType Directory -Force -Path (Join-Path $root ".tools") | Out-Null
    [System.IO.File]::WriteAllText($path, $value, (New-Object System.Text.UTF8Encoding($false)))
    return @{ Value = $value; Source = ".tools\$FileName（首次生成）" }
}

$jwtSecret = Resolve-FantasySecret "FANTASY_JWT_SECRET" "dev-jwt-secret.txt" 32
$internalKey = Resolve-FantasySecret "FANTASY_INTERNAL_KEY" "dev-internal-key.txt" 16
Write-Host ("   JWT 密钥来源：{0}（{1} 字符）" -f $jwtSecret.Source, $jwtSecret.Value.Length) -ForegroundColor DarkGray
Write-Host ("   内部调用密钥来源：{0}（{1} 字符）" -f $internalKey.Source, $internalKey.Value.Length) -ForegroundColor DarkGray

# 本地开发也带上支付配置：.tools\local\pay\server.env（gitignore，避免密钥入库）
# 里面有 FANTASY_PAY_ALIPAY_* 的完整参数；没有这个文件就跳过（本地仍可用模拟充值）
$payEnvFile = Join-Path $root ".tools\local\pay\server.env"
if (Test-Path $payEnvFile) {
    foreach ($line in (Get-Content $payEnvFile)) {
        if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.+)$') {
            [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
        }
    }
    Write-Host "   本地支付配置：已从 .tools\local\pay\server.env 载入" -ForegroundColor DarkGray
}

if ($Profile -and $Profile -notin @('dev', 'prod')) {
    throw "未知 profile：$Profile（可选 dev / prod，留空表示不激活 profile）"
}

if ($Rebuild) {
    $mavenExe = Resolve-FantasyMaven
    Write-Host ">> 重新编译后端（$mavenExe）..." -ForegroundColor Cyan
    Push-Location $backend
    try {
        & $mavenExe -B -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw "Maven 打包失败（exit $LASTEXITCODE）" }
    } finally {
        Pop-Location
    }
}

$catalog = @(
    @{ Key = 'user';    Name = 'user-service';    Jar = 'fantasy-user-service\target\fantasy-user-service.jar';       Port = 8081 },
    @{ Key = 'music';   Name = 'music-service';   Jar = 'fantasy-music-service\target\fantasy-music-service.jar';     Port = 8082 },
    @{ Key = 'library'; Name = 'library-service'; Jar = 'fantasy-library-service\target\fantasy-library-service.jar'; Port = 8083 },
    @{ Key = 'ai';      Name = 'ai-service';      Jar = 'fantasy-ai-service\target\fantasy-ai-service.jar';           Port = 8084 },
    @{ Key = 'gateway'; Name = 'gateway';         Jar = 'fantasy-gateway\target\fantasy-gateway.jar';                 Port = 8080 }
)

$selected = @()
# 兼容两种写法：-Services user,library（单个字符串）与 -Services @('user','library')
$requested = @()
foreach ($item in $Services) {
    $requested += ($item -split ',') | ForEach-Object { $_.Trim() } | Where-Object { $_ }
}
foreach ($item in $requested) {
    $hit = $catalog | Where-Object { $_.Key -eq $item -or $_.Name -eq $item } | Select-Object -First 1
    if (-not $hit) {
        throw "未知服务 '$item'，可选：user / music / library / ai / gateway"
    }
    if (-not ($selected | Where-Object { $_.Name -eq $hit.Name })) {
        $selected += $hit
    }
}
if ($selected.Count -eq 0) {
    throw "至少选择一个服务"
}

# 固定按依赖顺序启动：user -> music -> library -> ai -> gateway
$order = @('user', 'music', 'library', 'ai', 'gateway')
$selected = @($order | ForEach-Object {
    $key = $_
    $selected | Where-Object { $_.Key -eq $key }
})

function Test-PortInUse([int]$port) {
    $conn = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue
    return ($null -ne $conn)
}

if ($Profile -eq 'dev') {
    Write-Host ">> 模式：dev-lite（Nacos 关闭，服务通过本地静态地址互访）" -ForegroundColor Cyan
}

$jvmArgs = if ($Profile -eq 'dev') {
    '-Xms128m -Xmx384m -XX:MaxMetaspaceSize=192m -XX:+UseSerialGC -Xss512k'
} else {
    '-Xms256m -Xmx768m'
}
# dev 模式把 Nacos 开关放在命令行：配置导入发生在 profile 文件之前，
# 只有命令行参数能让 spring.config.import 里的 optional:nacos: 直接跳过（不连 Nacos，也不读本地快照）。
# 不指定 profile 时（完整 Nacos 模式）必须显式把 default profile 置空：
# 各服务 application.yml 里写了 spring.profiles.default=dev（方便 IDEA 里直接 Run / 裸 jar 启动），
# 不置空的话完整模式会静默退化成 dev-lite，服务不会注册到 Nacos。
$profileArg = if ($Profile -eq 'dev') {
    " --spring.profiles.active=dev --spring.cloud.nacos.config.enabled=false --spring.cloud.nacos.discovery.enabled=false"
} elseif ($Profile) {
    " --spring.profiles.active=$Profile"
} else {
    " --spring.profiles.default="
}

$started = @()
foreach ($svc in $selected) {
    $jar = Join-Path $backend $svc.Jar
    if (-not (Test-Path $jar)) {
        throw "未找到 $jar，请先执行 mvn -DskipTests package 或使用 -Rebuild"
    }
    $pidFile = Join-Path $logs ("{0}.pid" -f $svc.Name)
    if (Test-PortInUse $svc.Port) {
        Write-Host ">> $($svc.Name) 端口 $($svc.Port) 已被占用，跳过启动" -ForegroundColor Yellow
        continue
    }
    $out = Join-Path $logs ("{0}.log" -f $svc.Name)
    $err = Join-Path $logs ("{0}.err.log" -f $svc.Name)
    # 用 Start-Process 直接拉起 JVM：既能让 WMI/cmd 的引号嵌套问题消失，
    # 又能保证用的是上面选出来的 JDK 21（绝对路径，不受 WMI 环境变量影响）。
    $argList = @($jvmArgs -split '\s+' | Where-Object { $_ })
    # 系统属性优先级高于 application.yml / Nacos 配置，四个服务必须用同一组密钥，否则 token 与身份头都对不上
    $argList += @("-Dfantasy.jwt.secret=$($jwtSecret.Value)", "-Dfantasy.internal.key=$($internalKey.Value)")
    $argList += @("-Dfile.encoding=UTF-8", "-Duser.timezone=Asia/Shanghai", "-jar", $jar)
    if ($profileArg) {
        $argList += @($profileArg -split '\s+' | Where-Object { $_ })
    }
    $proc = Start-Process -FilePath $javaExe -ArgumentList $argList `
        -WorkingDirectory $root -WindowStyle Hidden `
        -RedirectStandardOutput $out -RedirectStandardError $err -PassThru
    Set-Content -Path $pidFile -Value $proc.Id -Encoding ascii
    Write-Host ">> 启动 $($svc.Name) (PID $($proc.Id), 端口 $($svc.Port))" -ForegroundColor Green
    $started += $svc
    Start-Sleep -Milliseconds 500
}

if ($SkipWait) { return }
if ($started.Count -eq 0) {
    Write-Host ">> 没有需要启动的服务" -ForegroundColor Yellow
    return
}

# 并行健康检查：一次循环里轮询所有待启动服务，整体等待时间比串行短
Write-Host ">> 等待服务就绪 ..." -ForegroundColor Cyan
$deadline = (Get-Date).AddSeconds(180)
$pending = [System.Collections.ArrayList]::new()
foreach ($svc in $started) { [void]$pending.Add($svc) }

while ($pending.Count -gt 0 -and (Get-Date) -lt $deadline) {
    foreach ($svc in @($pending)) {
        try {
            $resp = Invoke-RestMethod -Uri ("http://127.0.0.1:{0}/actuator/health" -f $svc.Port) -TimeoutSec 2
            if ($resp.status -eq "UP") {
                Write-Host ("   [OK] {0} - http://127.0.0.1:{1}" -f $svc.Name, $svc.Port) -ForegroundColor Green
                [void]$pending.Remove($svc)
            }
        } catch {
            # 还没起来，下一轮继续
        }
    }
    if ($pending.Count -gt 0) { Start-Sleep -Milliseconds 800 }
}

foreach ($svc in $pending) {
    Write-Host ("   [FAIL] {0} 未在 180 秒内就绪，请查看 logs/{0}.log 与 logs/{0}.err.log" -f $svc.Name) -ForegroundColor Red
}

Write-Host ">> 网关入口：http://127.0.0.1:8080" -ForegroundColor Cyan
