#!/usr/bin/env bash
# 幻乐 Fantasy Music — 服务器侧一键准备脚本
#
# 适用：阿里云轻量应用服务器（宝塔 Linux 面板版 / Alibaba Cloud Linux 3 / CentOS 8 系）
# 用法：把本文件内容粘到「宝塔面板 → 命令助手」或 SSH 终端执行，或用
#       bash deploy/server-setup.sh
#
# 做三件事：① 内存不足时加 swap ② 安装 Docker 与 compose 插件 ③ 打印后续步骤
set -euo pipefail

log() { printf '\n\033[36m[%s]\033[0m %s\n' "$(date +%H:%M:%S)" "$*"; }
warn() { printf '\033[33m[警告]\033[0m %s\n' "$*"; }

# ---------- ① 内存检查 ----------
log "检查内存"
mem_mb=$(awk '/MemTotal/{printf "%d", $2/1024}' /proc/meminfo)
swap_mb=$(awk '/SwapTotal/{printf "%d", $2/1024}' /proc/meminfo)
echo "  物理内存: ${mem_mb} MB    当前 swap: ${swap_mb} MB"
echo "  本项目最低需求: 2048 MB(极限调优) / 4096 MB(流畅)"

if [ "$mem_mb" -lt 2048 ] && [ "$swap_mb" -lt 1024 ]; then
  warn "内存不足 2GB，创建 4GB swap 兜底（能跑起来，但启动慢、并发能力差）"
  if swapon --show | grep -q '/swapfile'; then
    echo "  已存在 /swapfile，跳过"
  else
    if command -v fallocate >/dev/null 2>&1; then
      fallocate -l 4G /swapfile || dd if=/dev/zero of=/swapfile bs=1M count=4096
    else
      dd if=/dev/zero of=/swapfile bs=1M count=4096
    fi
    chmod 600 /swapfile
    mkswap /swapfile
    swapon /swapfile
    grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
    sysctl -w vm.swappiness=60 >/dev/null
    grep -q '^vm.swappiness' /etc/sysctl.conf || echo 'vm.swappiness=60' >> /etc/sysctl.conf
    echo "  swap 已启用: $(swapon --show | tail -1)"
  fi
fi

# ---------- ② 安装 Docker ----------
log "检查 Docker"
if command -v docker >/dev/null 2>&1; then
  echo "  已安装: $(docker --version)"
else
  echo "  未安装，开始安装（使用阿里云镜像源）"
  if command -v dnf >/dev/null 2>&1; then
    PKG=dnf
  elif command -v yum >/dev/null 2>&1; then
    PKG=yum
  else
    echo "  找不到 dnf/yum，请手动安装 Docker 后重跑本脚本" >&2
    exit 1
  fi
  $PKG install -y dnf-plugins-core 2>/dev/null || $PKG install -y yum-utils || true
  $PKG config-manager --add-repo https://mirrors.aliyun.com/docker-ce/linux/centos/docker-ce.repo \
    || $PKG-config-manager --add-repo https://mirrors.aliyun.com/docker-ce/linux/centos/docker-ce.repo || true
  $PKG install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
  systemctl enable --now docker
  echo "  安装完成: $(docker --version)"
fi

if ! docker compose version >/dev/null 2>&1; then
  warn "缺少 compose 插件，尝试安装"
  dnf install -y docker-compose-plugin || yum install -y docker-compose-plugin || true
fi
docker compose version || { echo "docker compose 不可用，请手动安装 compose v2 插件" >&2; exit 1; }

# ---------- ③ 提示后续步骤 ----------
log "准备完成，接下来的步骤"
cat <<'EOF'
  1) 阿里云控制台 → 轻量应用服务器 → 防火墙：放行 80（要 HTTPS 再加 443）
     注意：只放行 80/443，不要放行 8080/3306/6379/8888 的入方向

  2) 拉代码（仓库是私有的，需要先配置凭据或部署密钥）
     git clone <你的仓库地址> MusicPlatform && cd MusicPlatform

  3) 生成配置
     cp deploy/.env.example deploy/.env
     sed -i "s|^MYSQL_ROOT_PASSWORD=.*|MYSQL_ROOT_PASSWORD=$(openssl rand -base64 18)|" deploy/.env
     sed -i "s|^MYSQL_PASSWORD=.*|MYSQL_PASSWORD=$(openssl rand -base64 18)|" deploy/.env
     sed -i "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -base64 48)|" deploy/.env
    sed -i "s|^INTERNAL_KEY=.*|INTERNAL_KEY=$(openssl rand -base64 48)|" deploy/.env

  4) 低内存机器先调小 JVM 堆（1GB/2GB 内存必做）
     sed -i 's|-Xmx384m|-Xmx256m|g; s|-Xmx512m|-Xmx320m|g; s|-Xms128m|-Xms64m|g; s|-Xms192m|-Xms96m|g' deploy/docker-compose.yml

  5) 构建并启动（首次 20-40 分钟，主要耗在拉基础镜像和编译）
     docker compose -f deploy/docker-compose.yml up -d --build

  6) 看状态与日志
     docker compose -f deploy/docker-compose.yml ps
     docker compose -f deploy/docker-compose.yml logs -f gateway

  7) 初始化演示数据（可选，需要 python3）
     python3 scripts/seed_demo_data.py
EOF
