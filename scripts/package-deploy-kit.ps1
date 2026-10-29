# 打包「预编译部署包」：把已经构建好的 jar 与前端产物 + 部署文件打成一个 tar.gz，
# 上传到服务器解压后一条命令即可启动，服务器上不需要 Maven / Node / JDK。
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File scripts\package-deploy-kit.ps1
#   产物：dist-deploy\fantasy-deploy-kit.tar.gz

param(
    [string]$OutDir = "dist-deploy"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$jars = @{
    'user'    = 'backend\fantasy-user-service\target\fantasy-user-service.jar'
    'music'   = 'backend\fantasy-music-service\target\fantasy-music-service.jar'
    'library' = 'backend\fantasy-library-service\target\fantasy-library-service.jar'
    'gateway' = 'backend\fantasy-gateway\target\fantasy-gateway.jar'
}

Write-Host ">> 检查构建产物 ..." -ForegroundColor Cyan
foreach ($k in $jars.Keys) {
    if (-not (Test-Path $jars[$k])) {
        throw "缺少 $($jars[$k])，请先执行 mvn -B -DskipTests package"
    }
}
if (-not (Test-Path 'frontend\dist\index.html')) {
    throw "缺少 frontend\dist，请先执行 cd frontend; npm run build"
}

$kit = Join-Path $OutDir 'fantasy-deploy-kit'
if (Test-Path $kit) { Remove-Item $kit -Recurse -Force }
New-Item -ItemType Directory -Force -Path (Join-Path $kit 'backend'), (Join-Path $kit 'web') | Out-Null

Write-Host ">> 拷贝 jar ..." -ForegroundColor Cyan
foreach ($k in $jars.Keys) {
    Copy-Item $jars[$k] (Join-Path $kit "backend\$k.jar") -Force
}

Write-Host ">> 拷贝前端产物 ..." -ForegroundColor Cyan
Copy-Item 'frontend\dist\*' (Join-Path $kit 'web') -Recurse -Force

Write-Host ">> 拷贝部署文件 ..." -ForegroundColor Cyan
Copy-Item 'deploy\nginx.conf'                      (Join-Path $kit 'nginx.conf') -Force
Copy-Item 'deploy\Dockerfile.backend.prebuilt'     (Join-Path $kit 'Dockerfile.backend') -Force
Copy-Item 'deploy\Dockerfile.frontend.prebuilt'    (Join-Path $kit 'Dockerfile.frontend') -Force
Copy-Item 'deploy\docker-compose.prebuilt.yml'     (Join-Path $kit 'docker-compose.yml') -Force
Copy-Item 'deploy\server-install.sh'               (Join-Path $kit 'server-install.sh') -Force
Copy-Item 'deploy\.env.example'                    (Join-Path $kit '.env.example') -Force
Copy-Item 'deploy\.env.small'                      (Join-Path $kit '.env.small') -Force
Copy-Item 'deploy\mysql-init'                      (Join-Path $kit 'mysql-init') -Recurse -Force

@'
幻乐 Fantasy Music — 预编译部署包
================================

上传到服务器后：

  tar xzf fantasy-deploy-kit.tar.gz
  cd fantasy-deploy-kit
  bash server-install.sh

脚本会自动：加 swap（内存不足 2GB 时）→ 装 Docker → 处理 80 端口占用
→ 生成带随机密码的 .env → 构建镜像并启动 → 等待接口就绪。

需要先做：阿里云控制台 → 轻量应用服务器 → 防火墙 → 放行 TCP 80。

演示账号 fantasy / fantasy123 需要单独初始化（可选）：
  在仓库目录执行 python3 scripts/seed_demo_data.py
'@ | Set-Content -Path (Join-Path $kit 'README.txt') -Encoding utf8

# 服务器侧脚本必须是 LF，否则容器/解释器报 bad interpreter
foreach ($sh in @('server-install.sh', 'mysql-init\01-create-db.sh')) {
    $p = Join-Path $kit $sh
    $t = [System.IO.File]::ReadAllText($p) -replace "`r`n", "`n"
    [System.IO.File]::WriteAllText($p, $t, (New-Object System.Text.UTF8Encoding($false)))
}

Write-Host ">> 打包 ..." -ForegroundColor Cyan
$tar = Join-Path $OutDir 'fantasy-deploy-kit.tar.gz'
if (Test-Path $tar) { Remove-Item $tar -Force }
Push-Location $OutDir
& tar.exe -czf 'fantasy-deploy-kit.tar.gz' 'fantasy-deploy-kit'
$code = $LASTEXITCODE
Pop-Location
if ($code -ne 0) { throw "tar 打包失败，退出码 $code" }

$sizeMb = [math]::Round((Get-Item $tar).Length / 1MB, 1)
Write-Host ""
Write-Host ">> 完成：$tar（$sizeMb MB）" -ForegroundColor Green
Write-Host "   上传后执行：tar xzf fantasy-deploy-kit.tar.gz && cd fantasy-deploy-kit && bash server-install.sh"
