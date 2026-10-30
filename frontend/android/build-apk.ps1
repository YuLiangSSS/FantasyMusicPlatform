<#
.SYNOPSIS
    幻乐 Fantasy Music - 一键打包 Android APK

.DESCRIPTION
    自动完成以下步骤，无需 IDEA：
      1. 检测 JDK 21 与 Android SDK
      2. 构建移动端前端（vite build --base=./）
      3. cap sync 同步到 Android 工程
      4. Gradle assembleRelease 编译并签名
      5. 复制安装包到 mobile\dist

.PARAMETER SkipWeb
    跳过前端构建与 cap sync，只重新编译 Android（仅改了原生代码时使用）

.PARAMETER NoOpen
    打包完成后不自动打开输出目录

.EXAMPLE
    .\build-apk.ps1

.EXAMPLE
    .\build-apk.ps1 -SkipWeb
#>
[CmdletBinding()]
param(
    [switch]$SkipWeb,
    [switch]$NoOpen
)

$ErrorActionPreference = 'Stop'

$AndroidDir = $PSScriptRoot
$FrontendDir = Split-Path -Parent $AndroidDir
$ProjectRoot = Split-Path -Parent $FrontendDir
$DistDir = Join-Path $ProjectRoot 'mobile\dist'
$LogDir = Join-Path $ProjectRoot 'logs'
$LogFile = Join-Path $LogDir 'build-apk.log'
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null

function Write-Step([string]$Message) {
    Write-Host ''
    Write-Host ('==> ' + $Message) -ForegroundColor Cyan
}

function Write-Info([string]$Message) {
    Write-Host ('    ' + $Message) -ForegroundColor DarkGray
}

function Write-Ok([string]$Message) {
    Write-Host ('[OK] ' + $Message) -ForegroundColor Green
}

function Write-Err([string]$Message) {
    Write-Host ('[FAIL] ' + $Message) -ForegroundColor Red
}

function Get-JavaMajor([string]$javaHome) {
    # 优先读取 JDK 自带的 release 文件，避免 java -version 写 stderr 触发 PowerShell 异常
    $release = Join-Path $javaHome 'release'
    if (Test-Path $release) {
        $line = Get-Content $release -ErrorAction SilentlyContinue |
            Where-Object { $_ -match '^JAVA_VERSION=' } |
            Select-Object -First 1
        if ($line -and ($line -match '"(\d+)(?:\.(\d+))?')) {
            $major = [int]$Matches[1]
            if ($major -eq 1 -and $Matches[2]) {
                $major = [int]$Matches[2]
            }
            return $major
        }
    }

    # 兜底：通过 cmd 执行 java -version，合并 stderr 后再解析
    $java = Join-Path $javaHome 'bin\java.exe'
    if (-not (Test-Path $java)) {
        return 0
    }
    $previous = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        $output = (& cmd.exe /c "`"$java`" -version 2>&1") -join "`n"
        if ($output -match 'version "(\d+)(?:\.(\d+))?') {
            $major = [int]$Matches[1]
            if ($major -eq 1 -and $Matches[2]) {
                $major = [int]$Matches[2]
            }
            return $major
        }
    } catch {
        # 忽略
    } finally {
        $ErrorActionPreference = $previous
    }
    return 0
}

function Resolve-Jdk {
    $candidates = New-Object System.Collections.Generic.List[string]
    if ($env:JAVA_HOME) {
        $candidates.Add($env:JAVA_HOME)
    }
    $bases = @(
        'C:\Program Files\Java',
        'C:\Program Files\Eclipse Adoptium',
        'C:\Program Files\Microsoft',
        (Join-Path $env:USERPROFILE '.jdks')
    )
    foreach ($base in $bases) {
        if (Test-Path $base) {
            Get-ChildItem $base -Directory -ErrorAction SilentlyContinue | ForEach-Object {
                $candidates.Add($_.FullName)
            }
        }
    }

    $valid = @()
    foreach ($path in $candidates) {
        $java = Join-Path $path 'bin\java.exe'
        $javac = Join-Path $path 'bin\javac.exe'
        if (-not (Test-Path $java) -or -not (Test-Path $javac)) {
            continue
        }
        $major = Get-JavaMajor $path
        # Gradle 8.14.3 支持的最高 Java 版本为 24，Android Gradle Plugin 需要 17+
        if ($major -ge 17 -and $major -le 24) {
            $valid += [pscustomobject]@{ Path = $path; Major = $major }
        }
    }
    if ($valid.Count -eq 0) {
        return $null
    }
    $preferred = $valid | Where-Object { $_.Major -eq 21 } | Select-Object -First 1
    if ($preferred) {
        return $preferred.Path
    }
    return ($valid | Sort-Object Major -Descending | Select-Object -First 1).Path
}

function Resolve-AndroidSdk {
    $localProps = Join-Path $AndroidDir 'local.properties'
    if (Test-Path $localProps) {
        $line = Get-Content $localProps -ErrorAction SilentlyContinue |
            Where-Object { $_ -match '^\s*sdk\.dir\s*=' } |
            Select-Object -First 1
        if ($line) {
            $value = ($line -replace '^\s*sdk\.dir\s*=', '').Trim()
            $value = $value.Replace('\\', '\').Replace('\:', ':')
            if (Test-Path $value) {
                return $value
            }
        }
    }
    foreach ($path in @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA 'Android\Sdk'))) {
        if ($path -and (Test-Path $path)) {
            return $path
        }
    }
    return $null
}

$transcriptStarted = $false
try {
    Start-Transcript -Path $LogFile -Force | Out-Null
    $transcriptStarted = $true
} catch {
    # 日志不可用不影响打包
}

$exitCode = 1
try {
    Write-Host ''
    Write-Host '==============================================' -ForegroundColor Magenta
    Write-Host '   幻乐 Fantasy Music - 打包 Android APK' -ForegroundColor Magenta
    Write-Host '==============================================' -ForegroundColor Magenta
    Write-Info ('项目目录: ' + $ProjectRoot)

    Write-Step '检查 JDK（需要 17-24，优先 21）'
    $jdk = Resolve-Jdk
    if (-not $jdk) {
        throw '未找到可用的 JDK（需要 17-24，推荐 JDK 21）。请安装 JDK 21 并配置 JAVA_HOME。'
    }
    $env:JAVA_HOME = $jdk
    $javaMajor = Get-JavaMajor $jdk
    Write-Ok ('JAVA_HOME = ' + $jdk + ' (Java ' + $javaMajor + ')')

    Write-Step '检查 Android SDK'
    $sdk = Resolve-AndroidSdk
    if (-not $sdk) {
        throw '未找到 Android SDK。请在 local.properties 中配置 sdk.dir，或设置 ANDROID_HOME。'
    }
    $env:ANDROID_HOME = $sdk
    $env:ANDROID_SDK_ROOT = $sdk
    if (-not (Test-Path (Join-Path $sdk 'platforms\android-36'))) {
        Write-Host '    提示：未找到 platforms\android-36，Gradle 可能会尝试自动下载' -ForegroundColor Yellow
    }
    if (-not (Test-Path (Join-Path $sdk 'build-tools\35.0.0'))) {
        Write-Host '    提示：未找到 build-tools\35.0.0，Gradle 可能会尝试自动下载' -ForegroundColor Yellow
    }
    Write-Ok ('ANDROID_HOME = ' + $sdk)

    $npm = Get-Command npm.cmd -ErrorAction SilentlyContinue
    if (-not $npm -and -not $SkipWeb) {
        throw '未找到 npm，请先安装 Node.js（https://nodejs.org）。'
    }

    if (-not $SkipWeb) {
        Write-Step '构建前端（移动端相对路径 base=./）'
        Push-Location $FrontendDir
        try {
            if (-not (Test-Path (Join-Path $FrontendDir 'node_modules'))) {
                Write-Info '首次运行，正在安装前端依赖（npm install）...'
                & npm.cmd install --no-audit --no-fund
                if ($LASTEXITCODE -ne 0) {
                    throw 'npm install 失败'
                }
            }
            & npm.cmd run build:mobile
            if ($LASTEXITCODE -ne 0) {
                throw '前端构建失败（npm run build:mobile）'
            }
            Write-Ok '前端构建完成'

            Write-Step '同步前端与插件到 Android 工程（cap sync）'
            $cap = Join-Path $FrontendDir 'node_modules\.bin\cap.cmd'
            if (Test-Path $cap) {
                & $cap sync android
            } else {
                & npx.cmd cap sync android
            }
            if ($LASTEXITCODE -ne 0) {
                throw 'cap sync 失败'
            }
            Write-Ok '资源同步完成'
        } finally {
            Pop-Location
        }
    } else {
        Write-Info '已跳过前端构建与 cap sync（-SkipWeb）'
    }

    # capacitor-cordova-android-plugins 是 cap sync 生成的（android/.gitignore 里忽略），
    # 但 app/capacitor.build.gradle 会 apply 它；缺了就会报
    # "Could not read script ... cordova.variables.gradle as it does not exist"
    $cordovaVars = Join-Path $AndroidDir 'capacitor-cordova-android-plugins\cordova.variables.gradle'
    if (-not (Test-Path $cordovaVars)) {
        $hint = '缺少 ' + $cordovaVars + '：这是 capacitor 生成的脚手架。请先不带 -SkipWeb 跑一次本脚本' +
                '（会自动执行 cap sync android），或手工执行 cd frontend; npm run mobile:sync'
        throw $hint
    }

    Write-Step 'Gradle 编译并签名（首次运行可能需要下载依赖，请耐心等待）'
    Push-Location $AndroidDir
    try {
        & (Join-Path $AndroidDir 'gradlew.bat') assembleRelease --no-daemon --console=plain
        if ($LASTEXITCODE -ne 0) {
            throw ('Gradle 构建失败（退出码 ' + $LASTEXITCODE + '）')
        }
    } finally {
        Pop-Location
    }

    Write-Step '收集安装包'
    $apk = Join-Path $AndroidDir 'app\build\outputs\apk\release\app-release.apk'
    if (-not (Test-Path $apk)) {
        throw ('未找到构建产物：' + $apk)
    }

    $versionName = '1.0.0'
    $gradleFile = Join-Path $AndroidDir 'app\build.gradle'
    $match = Select-String -Path $gradleFile -Pattern 'versionName\s+"([^"]+)"' | Select-Object -First 1
    if ($match) {
        $versionName = $match.Matches[0].Groups[1].Value
    }

    New-Item -ItemType Directory -Force -Path $DistDir | Out-Null
    $cnPath = Join-Path $DistDir ('幻乐-FantasyMusic-v' + $versionName + '.apk')
    $asciiPath = Join-Path $DistDir ('fantasy-music-v' + $versionName + '.apk')
    Copy-Item $apk $cnPath -Force
    Copy-Item $apk $asciiPath -Force

    $size = [math]::Round((Get-Item $cnPath).Length / 1MB, 2)
    Write-Host ''
    Write-Ok ('APK 打包完成：' + $cnPath)
    Write-Info ('大小：' + $size + ' MB / 版本：' + $versionName + ' / 包名：com.fantasy.music')
    Write-Info ('构建源文件：' + $apk)
    Write-Host ''
    Write-Host '    安装提示：把 APK 发到手机安装，首次打开填写电脑局域网地址（scripts\lan-info.ps1 可查看）' -ForegroundColor DarkGray

    $autoOpen = (-not $NoOpen) -and ($env:APK_BUILD_DOUBLE_CLICK -eq '1')
    if ($autoOpen) {
        try {
            Invoke-Item $DistDir
        } catch {
            # 打不开目录不影响结果
        }
    }

    $exitCode = 0
} catch {
    Write-Host ''
    Write-Err $_.Exception.Message
    Write-Host ''
    Write-Host '常见问题：' -ForegroundColor Yellow
    Write-Host '  1. JDK 版本：需要 17-24，推荐 JDK 21（设置 JAVA_HOME）' -ForegroundColor Yellow
    Write-Host '  2. Android SDK：检查 frontend/android/local.properties 的 sdk.dir' -ForegroundColor Yellow
    Write-Host '  3. 依赖下载失败：检查网络或 ~/.gradle/gradle.properties 中的代理' -ForegroundColor Yellow
    Write-Host ('详细日志：' + $LogFile) -ForegroundColor Yellow
} finally {
    if ($transcriptStarted) {
        try {
            Stop-Transcript | Out-Null
        } catch {
            # 忽略
        }
    }
}

exit $exitCode
