# 初始化 Nacos 配置中心数据（幂等，可重复执行）
param(
    [string]$Server = "http://127.0.0.1:8848",
    [string]$Group = "DEFAULT_GROUP"
)

$ErrorActionPreference = "Stop"

function Publish-Config([string]$DataId, [string]$Content) {
    $body = @{
        dataId  = $DataId
        group   = $Group
        type    = "yaml"
        content = $Content
    }
    $resp = Invoke-RestMethod -Method Post -Uri "$Server/nacos/v1/cs/configs" -Body $body -TimeoutSec 10
    Write-Host ("   [发布] {0} -> {1}" -f $DataId, $resp) -ForegroundColor Green
}

Write-Host ">> 发布 Nacos 配置 ..." -ForegroundColor Cyan

$common = @'
# 幻乐 Fantasy Music - 公共配置（Nacos 配置中心）
# 注意：密钥一律从环境变量注入（start-backend.ps1 也会用 -D 覆盖），不要把真实密钥写进配置中心的可读文本
fantasy:
  platform:
    name: 幻乐 Fantasy Music
    version: 1.0.0
    banner: 幻乐 · Nacos 配置中心已接管（微服务配置统一管理）
  jwt:
    secret: ${FANTASY_JWT_SECRET:}
    expire-hours: 168
  internal:
    key: ${FANTASY_INTERNAL_KEY:}
  upload:
    dir: ./uploads
    url-prefix: /uploads
'@

$gateway = @'
# 网关专属配置
logging:
  level:
    com.fantasy.gateway: info
    org.springframework.cloud.gateway: warn
fantasy:
  gateway:
    request-log: false
  internal:
    key: ${FANTASY_INTERNAL_KEY:}
'@

$user = @'
# 用户服务配置
spring:
  datasource:
    driver-class-name: com.mysql.cj.jdbc.Driver
    url: jdbc:mysql://127.0.0.1:3307/fantasy_music?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
    username: root
    password: Fantasy@2026
  data:
    redis:
      host: 127.0.0.1
      port: 6380
      database: 0
      timeout: 3s
'@

$music = @'
# 曲库服务配置（音乐信息全部存储于 Redis）
spring:
  data:
    redis:
      host: 127.0.0.1
      port: 6380
      database: 0
      timeout: 3s
fantasy:
  music:
    seed-enabled: true
    force-reseed: false
'@

$library = @'
# 歌单服务配置
spring:
  datasource:
    driver-class-name: com.mysql.cj.jdbc.Driver
    url: jdbc:mysql://127.0.0.1:3307/fantasy_music?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
    username: root
    password: Fantasy@2026
fantasy:
  library:
    max-playlists: 50
    max-songs-per-playlist: 500
'@

Publish-Config "fantasy-common.yaml" $common
Publish-Config "fantasy-gateway.yaml" $gateway
Publish-Config "fantasy-user-service.yaml" $user
Publish-Config "fantasy-music-service.yaml" $music
Publish-Config "fantasy-library-service.yaml" $library

Write-Host ">> 配置发布完成，可在 Nacos 控制台 http://127.0.0.1:8848/nacos 查看" -ForegroundColor Cyan
