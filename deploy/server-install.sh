#!/usr/bin/env bash
# 幻乐 Fantasy Music — 部署包一键安装（在部署包目录内执行）
#
# 用法：
#   tar xzf fantasy-deploy-kit.tar.gz
#   cd fantasy-deploy-kit
#   bash server-install.sh
#
# 适合：阿里云轻量应用服务器 1GB/2GB 内存 + 宝塔面板系统
# 做的事：加 swap → 装 Docker → 处理 80 端口占用 → 生成 .env → 构建并启动 → 等待就绪
set -euo pipefail

log()  { printf '\n\033[36m[%s]\033[0m %s\n' "$(date +%H:%M:%S)" "$*"; }
ok()   { printf '\033[32m  ✓\033[0m %s\n' "$*"; }
warn() { printf '\033[33m  ! \033[0m %s\n' "$*"; }

log "0/6 检查部署包完整性"
for f in Dockerfile.backend Dockerfile.frontend docker-compose.yml nginx.conf \
         backend/user.jar backend/music.jar backend/library.jar backend/gateway.jar web/index.html; do
  [ -e "$f" ] || { echo "缺少文件: $f（请确认在部署包目录内执行）" >&2; exit 1; }
done
ok "文件齐全"

log "1/6 内存与 swap"
mem_mb=$(awk '/MemTotal/{printf "%d", $2/1024}' /proc/meminfo)
swap_mb=$(awk '/SwapTotal/{printf "%d", $2/1024}' /proc/meminfo)
echo "  内存 ${mem_mb} MB / swap ${swap_mb} MB"
if [ "$mem_mb" -lt 2048 ]; then
  target_swap_mb=4096
  if [ "$swap_mb" -lt "$target_swap_mb" ]; then
    add_mb=$((target_swap_mb - swap_mb))
    warn "内存偏小，把 swap 补到 ${target_swap_mb}MB（追加 ${add_mb}MB）"
    extra=/swapfile.extra
    if swapon --show | grep -q "$extra"; then
      ok "$extra 已存在"
    else
      (fallocate -l "${add_mb}M" "$extra" || dd if=/dev/zero of="$extra" bs=1M count="$add_mb") 2>/dev/null
      chmod 600 "$extra"
      mkswap "$extra" >/dev/null
      swapon "$extra"
      grep -q "^$extra" /etc/fstab || echo "$extra none swap sw 0 0" >> /etc/fstab
    fi
    sysctl -w vm.swappiness=60 >/dev/null
    grep -q '^vm.swappiness' /etc/sysctl.conf || echo 'vm.swappiness=60' >> /etc/sysctl.conf
    ok "swap 合计 $(awk '/SwapTotal/{printf "%d", $2/1024}' /proc/meminfo) MB"
  else
    ok "swap 已足够（${swap_mb}MB）"
  fi
else
  ok "内存充足（${mem_mb}MB），不调整 swap"
fi

log "2/6 Docker"
if ! command -v docker >/dev/null 2>&1; then
  if command -v apt-get >/dev/null 2>&1; then
    # Debian / Ubuntu：优先发行版包（走国内 Ubuntu 源，比官方脚本稳）
    warn "未安装，使用 apt 安装（Ubuntu/Debian）"
    export DEBIAN_FRONTEND=noninteractive
    apt-get update -y
    apt-get install -y ca-certificates curl
    apt-get install -y docker.io || true
    # compose v2 插件：Ubuntu 22.04+ 叫 docker-compose-v2
    apt-get install -y docker-compose-v2 || apt-get install -y docker-compose-plugin || apt-get install -y docker-compose || true
    # 兜底：发行版包不可用时才试官方脚本（get.docker.com 国内常不可达）
    if ! command -v docker >/dev/null 2>&1; then
      warn "发行版包不可用，尝试官方脚本"
      if curl -fsSL --max-time 20 https://get.docker.com -o /tmp/get-docker.sh 2>/dev/null; then
        sh /tmp/get-docker.sh || true
      fi
    fi
    systemctl enable --now docker || true
  elif command -v dnf >/dev/null 2>&1 || command -v yum >/dev/null 2>&1; then
    # RHEL 系（阿里云 Linux / CentOS / Anolis）
    warn "未安装，使用阿里云镜像源安装（RHEL 系）"
    if command -v dnf >/dev/null 2>&1; then PKG=dnf; else PKG=yum; fi
    $PKG install -y dnf-plugins-core >/dev/null 2>&1 || $PKG install -y yum-utils >/dev/null 2>&1 || true
    $PKG config-manager --add-repo https://mirrors.aliyun.com/docker-ce/linux/centos/docker-ce.repo >/dev/null 2>&1 || true
    $PKG install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
    systemctl enable --now docker
  else
    echo "不支持的系统：既没有 apt-get 也没有 dnf/yum，请手动安装 Docker 后重跑" >&2
    exit 1
  fi
fi

# compose 可能是 v2 插件（docker compose）或独立的 v1（docker-compose），统一成可用命令
if docker compose version >/dev/null 2>&1; then
  COMPOSE="docker compose"
elif command -v docker-compose >/dev/null 2>&1; then
  COMPOSE="docker-compose"
  warn "只有 compose v1，将以 docker-compose 兼容模式运行"
else
  echo "docker compose 不可用：请安装 docker-compose-plugin（apt: docker-compose-v2）" >&2
  exit 1
fi
ok "$(docker --version)"
ok "$($COMPOSE version | head -1)"

# 配置国内镜像加速：Docker Hub 在国内经常完全不可达（实测阿里云 ECS 上超时）
if [ ! -f /etc/docker/daemon.json ]; then
  mkdir -p /etc/docker
  cat > /etc/docker/daemon.json <<'JSON'
{
  "registry-mirrors": [
    "https://docker.1ms.run",
    "https://docker.xuanyuan.me"
  ]
}
JSON
  systemctl restart docker || true
  sleep 3
  ok "已配置镜像加速（docker.1ms.run / docker.xuanyuan.me）"
else
  ok "已存在 /etc/docker/daemon.json，保持你的配置"
fi

log "3/6 检查 80 端口占用"
if ss -lntp 2>/dev/null | grep -qE ':80 '; then
  holder=$(ss -lntp 2>/dev/null | grep -E ':80 ' | head -1)
  warn "80 端口已被占用：$holder"
  if systemctl is-active --quiet nginx 2>/dev/null; then
    warn "检测到系统 nginx（宝塔面板默认站点）占用 80，停止并禁用以免冲突"
    systemctl stop nginx || true
    systemctl disable nginx >/dev/null 2>&1 || true
    ok "已停止系统 nginx；如需恢复：systemctl enable --now nginx"
  else
    warn "占用者不是系统 nginx，请先自行释放 80 端口（或改 .env 里 WEB_PORT）"
  fi
else
  ok "80 端口空闲"
fi

log "4/6 生成 .env"
if [ -f .env ]; then
  ok ".env 已存在，跳过（如需重置请删除后重跑）"
else
  if [ "$mem_mb" -lt 2048 ] && [ -f .env.small ]; then
    cp .env.small .env
    ok "内存 ${mem_mb}MB < 2GB，使用小内存参数（.env.small）"
  else
    cp .env.example .env
    ok "使用标准参数（.env.example）"
  fi
  gen() { openssl rand -base64 24 2>/dev/null | tr -d '\n' || head -c 24 /dev/urandom | base64 | tr -d '\n'; }
  sed -i "s|^MYSQL_ROOT_PASSWORD=.*|MYSQL_ROOT_PASSWORD=$(gen)|" .env
  sed -i "s|^MYSQL_PASSWORD=.*|MYSQL_PASSWORD=$(gen)|" .env
  sed -i "s|^JWT_SECRET=.*|JWT_SECRET=$(gen)$(gen)|" .env
  sed -i "s|^INTERNAL_KEY=.*|INTERNAL_KEY=$(gen)$(gen)|" .env
  chmod 600 .env
  ok ".env 已生成（含随机密码、JWT secret 与内部调用密钥）"
fi

log "5/6 构建并启动（首次 5-15 分钟，取决于拉镜像速度）"
$COMPOSE up -d --build

log "6/6 等待服务就绪（最多 300 秒）"
ready=0
for i in $(seq 1 100); do
  sleep 3
  code=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1/api/music/home || true)
  if [ "$code" = "200" ]; then ready=1; break; fi
done

echo
$COMPOSE ps
if [ "$ready" = "1" ]; then
  ok "接口已就绪"
  ip=$(curl -s --max-time 3 https://api.ipify.org || echo "<服务器公网IP>")
  echo
  echo "  访问地址: http://${ip}/"
  echo "  演示账号: fantasy / fantasy123 （由 scripts/seed_demo_data.py 初始化，可选）"
else
  warn "300 秒内接口未返回 200，排查："
  echo "    $COMPOSE logs --tail=100 gateway"
  echo "    $COMPOSE logs --tail=100 user-service"
  echo "    $COMPOSE ps"
fi

cat <<'EOF'

常用命令：
  docker compose ps                        # 状态
  docker compose logs -f gateway           # 网关日志
  docker compose restart gateway           # 重启单个服务
  docker compose down                      # 停止（保留数据卷）
  docker compose down -v                   # ⚠️ 连数据一起删

注意：本机 1GB 内存，四个 JVM + MySQL 主要靠 swap 兜底，
     首次启动和长期运行都会比较吃力；升级到 2C4G 会明显顺畅。
EOF
