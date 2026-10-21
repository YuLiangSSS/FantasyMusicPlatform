# 启动幻乐后端微服务（Nacos 需先启动，见 start-infra.ps1）
param(
    [switch]$Rebuild,
    [switch]$SkipWait
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root "backend"
$logs = Join-Path $root "logs"
New-Item -ItemType Directory -Force -Path $logs | Out-Null

if ($Rebuild) {
    Write-Host ">> 重新编译后端 ..." -ForegroundColor Cyan
    Push-Location $backend
    & mvn -B -DskipTests package
    Pop-Location
}

$services = @(
    @{ Name = "user-service";    Jar = "fantasy-user-service\target\fantasy-user-service.jar";       Port = 8081 },
    @{ Name = "music-service";   Jar = "fantasy-music-service\target\fantasy-music-service.jar";     Port = 8082 },
    @{ Name = "library-service"; Jar = "fantasy-library-service\target\fantasy-library-service.jar"; Port = 8083 },
    @{ Name = "gateway";         Jar = "fantasy-gateway\target\fantasy-gateway.jar";                 Port = 8080 }
)

function Test-PortInUse([int]$port) {
    $conn = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue
    return ($null -ne $conn)
}

foreach ($svc in $services) {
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
    $command = "java -Xms256m -Xmx768m -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai -jar `"$jar`" > `"$out`" 2> `"$err`""
    $result = Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{
        CommandLine      = "cmd.exe /c $command"
        CurrentDirectory = $root
    }
    if ($result.ReturnValue -ne 0) {
        throw "启动 $($svc.Name) 失败，返回码 $($result.ReturnValue)"
    }
    Set-Content -Path $pidFile -Value $result.ProcessId -Encoding ascii
    Write-Host ">> 启动 $($svc.Name) (PID $($result.ProcessId), 端口 $($svc.Port))" -ForegroundColor Green
    Start-Sleep -Milliseconds 1200
}

if ($SkipWait) { return }

Write-Host ">> 等待服务就绪 ..." -ForegroundColor Cyan
foreach ($svc in $services) {
    $ok = $false
    for ($i = 0; $i -lt 120; $i++) {
        try {
            $resp = Invoke-RestMethod -Uri ("http://127.0.0.1:{0}/actuator/health" -f $svc.Port) -TimeoutSec 2
            if ($resp.status -eq "UP") { $ok = $true; break }
        } catch { Start-Sleep -Seconds 1 }
    }
    if ($ok) {
        Write-Host "   [OK] $($svc.Name) - http://127.0.0.1:$($svc.Port)" -ForegroundColor Green
    } else {
        Write-Host "   [FAIL] $($svc.Name) 未能就绪，请查看 logs/$($svc.Name).log" -ForegroundColor Red
    }
}
Write-Host ">> 网关入口：http://127.0.0.1:8080" -ForegroundColor Cyan
