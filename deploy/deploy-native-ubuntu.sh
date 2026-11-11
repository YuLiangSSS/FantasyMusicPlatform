#!/bin/bash
#
# 国内云服务器适用：实测 Docker Hub（registry-1.docker.io / auth.docker.io / get.docker.com）
# 在阿里云 ECS 上全部超时，且 200MB 以上的镜像层经国内镜像站仍会卡死；
# 而 Ubuntu 官方源（阿里云内网镜像）可达 60MB/s，因此本脚本走 apt 原生部署。
#
# 用法：scp deploy/deploy-native-ubuntu.sh root@<IP>:/root/ 后 ssh 执行
# 前置：服务器上已有部署包 backend/*.jar 与 web/（默认 /root/fantasy-deploy-kit）
set -uo pipefail

APP=/opt/fantasy
KIT=/root/fantasy-deploy-kit
log()  { printf '\n\033[36m[%s]\033[0m %s\n' "$(date +%H:%M:%S)" "$*"; }
ok()   { printf '\033[32m  ✓\033[0m %s\n' "$*"; }
warn() { printf '\033[33m  ! \033[0m %s\n' "$*"; }

log "1/8 安装依赖（apt）"
export DEBIAN_FRONTEND=noninteractive
apt-get update -y >/dev/null 2>&1
apt-get install -y openjdk-21-jre-headless nginx mysql-server redis-server >/tmp/apt.log 2>&1
if [ $? -ne 0 ]; then warn "apt 安装失败，日志尾部："; tail -15 /tmp/apt.log; exit 1; fi
ok "java: $(/usr/bin/java -version 2>&1 | head -1)"
ok "nginx: $(nginx -v 2>&1)"
ok "mysql: $(mysql --version | awk '{print $3}')"

log "2/8 目录与密钥"
mkdir -p "$APP"/{config,jars,web,uploads,logs}
if [ ! -f "$APP/fantasy.env" ]; then
  GEN() { openssl rand -base64 24 2>/dev/null | tr -d '\n' || head -c 24 /dev/urandom | base64 | tr -d '\n'; }
  DB_PW=$(GEN)
  JWT=$(GEN)$(GEN)
  INTERNAL=$(GEN)$(GEN)
  cat > "$APP/fantasy.env" <<EOF
SPRING_PROFILES_ACTIVE=prod
SPRING_CLOUD_NACOS_CONFIG_ENABLED=false
SPRING_CLOUD_NACOS_DISCOVERY_ENABLED=false
SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:3306/fantasy_music?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
SPRING_DATASOURCE_USERNAME=fantasy
SPRING_DATASOURCE_PASSWORD=$DB_PW
SPRING_DATA_REDIS_HOST=127.0.0.1
SPRING_DATA_REDIS_PORT=6379
FANTASY_JWT_SECRET=$JWT
FANTASY_INTERNAL_KEY=$INTERNAL
FANTASY_UPLOAD_DIR=$APP/uploads
SERVER_ADDRESS=127.0.0.1
EOF
  chmod 600 "$APP/fantasy.env"
  ok "已生成 $APP/fantasy.env（含随机数据库密码、JWT secret 与内部调用密钥）"
else
  ok "复用已有 $APP/fantasy.env"
fi
. "$APP/fantasy.env"

log "3/8 部署应用文件"
cp -f "$KIT"/backend/*.jar "$APP/jars/"
cp -rf "$KIT"/web/* "$APP/web/"
ok "jar: $(ls -1 "$APP/jars" | tr '\n' ' ')"
ok "前端文件数: $(find "$APP/web" -type f | wc -l)"

log "4/8 网关静态服务发现配置（覆盖 jar 内的容器名）"
cat > "$APP/config/application-prod.yml" <<'YML'
spring:
  cloud:
    nacos:
      discovery:
        enabled: false
      config:
        enabled: false
    discovery:
      client:
        simple:
          instances:
            fantasy-user-service:
              - uri: http://127.0.0.1:8081
            fantasy-music-service:
              - uri: http://127.0.0.1:8082
            fantasy-library-service:
              - uri: http://127.0.0.1:8083
logging:
  level:
    com.alibaba.nacos: warn
YML
ok "写入 $APP/config/application-prod.yml"

log "5/8 MySQL 调优 + 建库建号"
cat > /etc/mysql/mysql.conf.d/zz-fantasy.cnf <<'CNF'
[mysqld]
innodb_buffer_pool_size=256M
max_connections=100
character-set-server=utf8mb4
collation-server=utf8mb4_unicode_ci
default-time-zone='+08:00'
CNF
systemctl enable --now mysql >/dev/null 2>&1
systemctl restart mysql
sleep 5
mysql -uroot <<SQL
CREATE DATABASE IF NOT EXISTS fantasy_music CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'fantasy'@'localhost' IDENTIFIED BY '${SPRING_DATASOURCE_PASSWORD}';
CREATE USER IF NOT EXISTS 'fantasy'@'127.0.0.1' IDENTIFIED BY '${SPRING_DATASOURCE_PASSWORD}';
GRANT ALL PRIVILEGES ON fantasy_music.* TO 'fantasy'@'localhost';
GRANT ALL PRIVILEGES ON fantasy_music.* TO 'fantasy'@'127.0.0.1';
FLUSH PRIVILEGES;
SQL
if [ $? -ne 0 ]; then warn "MySQL 建库失败"; else ok "数据库 fantasy_music + 账号 fantasy 就绪"; fi
systemctl enable --now redis-server >/dev/null 2>&1
ok "redis: $(redis-cli ping 2>/dev/null)"

log "6/8 systemd 服务"
cat > /etc/systemd/system/fantasy@.service <<'UNIT'
[Unit]
Description=Fantasy Music - %i
After=network-online.target mysql.service redis-server.service
Wants=network-online.target

[Service]
Type=simple
WorkingDirectory=/opt/fantasy
EnvironmentFile=/opt/fantasy/fantasy.env
Environment=JAVA_OPTS=-Xms128m -Xmx384m -XX:MaxMetaspaceSize=192m -XX:+UseSerialGC
ExecStart=/bin/sh -c 'exec /usr/bin/java $JAVA_OPTS -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai -jar /opt/fantasy/jars/%i.jar'
Restart=on-failure
RestartSec=5
LimitNOFILE=65535

[Install]
WantedBy=multi-user.target
UNIT
mkdir -p /etc/systemd/system/fantasy@gateway.service.d
cat > /etc/systemd/system/fantasy@gateway.service.d/override.conf <<'OVR'
[Service]
Environment=JAVA_OPTS=-Xms192m -Xmx512m -XX:MaxMetaspaceSize=256m -XX:+UseSerialGC
OVR
systemctl daemon-reload
ok "unit 已写入（gateway 单独 512m 堆）"

log "7/8 Nginx 站点"
cat > /etc/nginx/sites-available/fantasy <<NGX
server {
    listen 80 default_server;
    listen [::]:80 default_server;
    server_name _;

    root $APP/web;
    index index.html;
    client_max_body_size 120m;
    server_tokens off;

    gzip on;
    gzip_comp_level 5;
    gzip_min_length 1k;
    gzip_types text/plain text/css application/json application/javascript image/svg+xml;

    location /api/ {
        proxy_pass http://127.0.0.1:8080;
        include proxy_params;
    }
    # ^~ 不能省：下面那条正则 location 优先级更高，会抢走 /uploads/*.mp3 与头像，
    # 导致 try_files 在站点根目录找不到文件而返回 404（表现为「音频文件不可用」）
    location ^~ /uploads/ {
        proxy_pass http://127.0.0.1:8080;
        include proxy_params;
        expires 7d;
        add_header Cache-Control "public";
    }
    location ~* \.(js|css|woff2?|svg|png|jpg|jpeg|gif|webp|ico|mp3)\$ {
        expires 7d;
        add_header Cache-Control "public";
        try_files \$uri =404;
    }
    location / {
        try_files \$uri \$uri/ /index.html;
    }
}
NGX
rm -f /etc/nginx/sites-enabled/default
ln -sf /etc/nginx/sites-available/fantasy /etc/nginx/sites-enabled/fantasy
if nginx -t >/dev/null 2>&1; then
  systemctl enable --now nginx >/dev/null 2>&1
  systemctl reload nginx
  ok "nginx 配置校验通过并已重载"
else
  warn "nginx 配置有误："; nginx -t 2>&1 | tail -5
fi

log "8/8 启动四个服务"
systemctl enable --now fantasy@user fantasy@music fantasy@library fantasy@gateway >/dev/null 2>&1
for i in $(seq 1 40); do
  sleep 3
  code=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1/api/music/home || true)
  [ "$code" = "200" ] && { ok "接口就绪（第 $((i*3)) 秒）"; break; }
done

echo
echo "=== 服务状态 ==="
for s in user music library gateway; do
  printf "%-8s %s\n" "$s" "$(systemctl is-active fantasy@$s)"
done
printf "%-8s %s\n" "nginx" "$(systemctl is-active nginx)"
printf "%-8s %s\n" "mysql" "$(systemctl is-active mysql)"
printf "%-8s %s\n" "redis" "$(systemctl is-active redis-server)"
echo
echo "=== 端口 ==="
ss -lntp 2>/dev/null | grep -E ':(80|8080|8081|8082|8083|3306|6379) ' | awk '{print $4, $6}'
echo
echo "=== 本机接口测试 ==="
for u in /api/music/home /api/meta/config; do
  printf "%-20s %s\n" "$u" "$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1$u)"
done
echo
echo "=== 内存占用 ==="
free -m | head -2
