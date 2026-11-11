#!/bin/bash
# 幻乐 Fantasy Music — 服务器端增量更新脚本
#
# 用法（通常由本机 scripts/push-update.ps1 自动调用）：
#   bash update-server.sh /root/fantasy-update.tar.gz          # 只应用变化的部分
#   bash update-server.sh /root/fantasy-update.tar.gz force    # 强制覆盖并重启全部
#
# 流程（重要：先预检、再比对、再停服务、然后才覆盖文件）：
#   0. 环境预检：检查 /opt/fantasy/fantasy.env，缺密钥（FANTASY_JWT_SECRET /
#      FANTASY_INTERNAL_KEY）就自动生成补齐 —— 代码新增的必填密钥不会因为旧 env 文件
#      缺失而把服务打成崩溃循环
#   1. 解压到临时目录
#   2. 逐个 jar 比对 sha256，得出需要更新的服务列表（此阶段不动任何文件）
#   3. 前端目录整体哈希比对，判断是否需要替换
#   4. 先停掉受影响的 service —— 避免覆盖运行中的 jar 导致旧进程抛
#      NoClassDefFoundError（热替换 jar 时 JVM 会从新包里加载残留类）
#   5. 覆盖 jar / 替换前端
#   6. 按 user → music → library → gateway 顺序启动并轮询接口到 200
#   7. 逐个服务核对「进程在跑 + 端口在听」，崩溃时直接把报错行抓出来
#
# 前提：已用 deploy/deploy-native-ubuntu.sh 部署过（/opt/fantasy + systemd 单元）
set -uo pipefail

APP=/opt/fantasy
ENV_FILE="$APP/fantasy.env"
PAYLOAD="${1:-/root/fantasy-update.tar.gz}"
MODE="${2:-}"
SERVICES=(user music library gateway ai)
declare -A PORTS=([user]=8081 [music]=8082 [library]=8083 [gateway]=8080 [ai]=8084)

ok()   { printf '\033[32m  ✓\033[0m %s\n' "$*"; }
warn() { printf '\033[33m  ! \033[0m %s\n' "$*"; }
log()  { printf '\n\033[36m[%s]\033[0m %s\n' "$(date +%H:%M:%S)" "$*"; }

[ -d "$APP" ] || { echo "找不到 $APP，请先用 deploy-native-ubuntu.sh 部署" >&2; exit 1; }
[ -f "$PAYLOAD" ] || { echo "找不到更新包 $PAYLOAD" >&2; exit 1; }

STAGE=$(mktemp -d /tmp/fantasy-update.XXXXXX) || exit 1
trap 'rm -rf "$STAGE"' EXIT

# ---------------------------------------------------------------------------
# 1/7 环境预检
# ---------------------------------------------------------------------------
log "1/7 环境预检（缺密钥会自动补齐；此阶段还没动任何服务）"
if [ ! -f "$ENV_FILE" ]; then
  echo "找不到 $ENV_FILE，请先执行 deploy/deploy-native-ubuntu.sh 生成" >&2
  exit 1
fi
chmod 600 "$ENV_FILE" 2>/dev/null || true

SECRETS_ROTATED=0
ensure_secret() {
  local name=$1 min=$2 bytes=$3 cur value
  cur=$(grep -m1 "^${name}=" "$ENV_FILE" | cut -d= -f2-)
  if [ "${#cur}" -ge "$min" ]; then
    ok "$name 已配置（${#cur} 字符）"
    return 0
  fi
  value=$(openssl rand -hex "$bytes" 2>/dev/null \
    || head -c "$bytes" /dev/urandom | od -An -tx1 | tr -d ' \n')
  if grep -q "^${name}=" "$ENV_FILE"; then
    sed -i "s|^${name}=.*|${name}=${value}|" "$ENV_FILE"
    warn "$name 存在但不满足 ${min} 字符要求，已重新生成（相关服务会全部重启）"
  else
    printf '%s=%s\n' "$name" "$value" >> "$ENV_FILE"
    warn "$name 缺失，已自动生成并写入 $ENV_FILE（请记录到密码管理器）"
  fi
  SECRETS_ROTATED=1
}
ensure_secret FANTASY_JWT_SECRET 32 48
ensure_secret FANTASY_INTERNAL_KEY 16 32

if ! grep -q '^SPRING_PROFILES_ACTIVE=prod' "$ENV_FILE"; then
  warn "SPRING_PROFILES_ACTIVE 不是 prod：服务会以默认/本地配置启动，生产环境请改成 prod"
fi
if [ "$SECRETS_ROTATED" = "1" ]; then
  warn "密钥有变动：本次会重启全部四个服务（否则旧 token 与身份头签名对不上）"
fi

log "2/7 解压更新包"
tar xzf "$PAYLOAD" -C "$STAGE" || { echo "解压失败" >&2; exit 1; }
ok "解压完成：$(du -sh "$STAGE" | awk '{print $1}')"

log "3/7 比对后端 jar（此阶段不改文件）"
CHANGED=()
for svc in "${SERVICES[@]}"; do
  src="$STAGE/jars/$svc.jar"
  [ -f "$src" ] || continue
  dst="$APP/jars/$svc.jar"
  h_new=$(sha256sum "$src" | awk '{print $1}')
  h_old=$([ -f "$dst" ] && sha256sum "$dst" | awk '{print $1}' || echo "missing")
  if [ "$h_new" != "$h_old" ] || [ "$MODE" = "force" ]; then
    CHANGED+=("$svc")
    ok "$svc.jar 需要更新"
  else
    echo "    $svc.jar 未变化"
  fi
done
if [ "$SECRETS_ROTATED" = "1" ]; then
  CHANGED=("${SERVICES[@]}")
  warn "因为密钥变化，全部服务都会重启"
fi

log "4/7 比对前端静态文件"
WEB_CHANGED=0
hash_dir() {
  ( cd "$1" 2>/dev/null && find . -type f -print0 | sort -z | xargs -0 sha256sum 2>/dev/null | sha256sum | awk '{print $1}' )
}
if [ -d "$STAGE/web" ]; then
  if [ "$(hash_dir "$APP/web")" != "$(hash_dir "$STAGE/web")" ] || [ "$MODE" = "force" ]; then
    WEB_CHANGED=1
    ok "前端有变化"
  else
    echo "    前端未变化"
  fi
else
  echo "    更新包里没有 web/，跳过"
fi

log "5/7 停止受影响的服务（避免覆盖运行中的 jar）"
if [ ${#CHANGED[@]} -gt 0 ]; then
  for svc in "${SERVICES[@]}"; do
    for c in "${CHANGED[@]}"; do
      if [ "$c" = "$svc" ]; then
        systemctl stop "fantasy@$svc"
        ok "已停止 fantasy@$svc"
        break
      fi
    done
  done
else
  echo "    无需停止任何服务"
fi

log "6/7 覆盖文件"
for svc in "${CHANGED[@]}"; do
  cp -f "$STAGE/jars/$svc.jar" "$APP/jars/$svc.jar"
  ok "已写入 $svc.jar（$(du -h "$APP/jars/$svc.jar" | awk '{print $1}')）"
done
if [ "$WEB_CHANGED" = "1" ]; then
  mkdir -p "$APP/web"
  find "$APP/web" -mindepth 1 -delete 2>/dev/null
  cp -rf "$STAGE/web/." "$APP/web/"
  ok "已替换前端文件（$(find "$APP/web" -type f | wc -l) 个）"
fi

# 6.5 数据库结构迁移：必须在重启服务之前 —— 新代码通常会读新表/新字段，
# 旧库缺列就会出现「Unknown column xxx」→ 接口 500。
if [ -d "$STAGE/migrations" ]; then
  mkdir -p "$APP/migrations"
  cp -f "$STAGE/migrations/"*.sql "$APP/migrations/" 2>/dev/null
fi
if [ "${SKIP_MIGRATIONS:-0}" = "1" ]; then
  warn "已跳过数据库迁移（SKIP_MIGRATIONS=1）"
elif [ -x /root/apply-migrations.sh ] || [ -f /root/apply-migrations.sh ]; then
  log "6.5/7 数据库结构迁移"
  if ! bash /root/apply-migrations.sh "$APP/migrations"; then
    # 迁移失败时不能让服务停在「已停止」状态：先把服务拉起来（旧代码 + 新库通常仍能跑），
    # 再把失败信息抛给调用方，避免一个失败的迁移把站点整死。
    echo "数据库迁移失败，先把服务启动起来，再排查迁移脚本" >&2
    for svc in "${CHANGED[@]}"; do
      systemctl start "fantasy@$svc" && ok "已启动 fantasy@$svc（迁移失败后的兜底启动）"
    done
    echo "数据库迁移失败：请先修好报错的迁移脚本（库已自动备份），然后重跑发版" >&2
    exit 1
  fi
else
  warn "服务器上没有 /root/apply-migrations.sh，跳过数据库迁移"
fi

log "7/7 启动服务并等待就绪"
if [ ${#CHANGED[@]} -gt 0 ]; then
  for svc in "${SERVICES[@]}"; do
    for c in "${CHANGED[@]}"; do
      if [ "$c" = "$svc" ]; then
        systemctl start "fantasy@$svc"
        ok "已启动 fantasy@$svc"
        break
      fi
    done
  done
  READY=0
  for i in $(seq 1 40); do
    sleep 3
    code=$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1/api/music/home || true)
    if [ "$code" = "200" ]; then READY=1; break; fi
  done
  if [ "$READY" = "1" ]; then
    ok "接口已恢复（$((i*3)) 秒）"
  else
    warn "接口 120 秒内未恢复（注意：2C4G 上四个服务一起启动可能要 60~90 秒，先确认不是启动慢）"
    for svc in "${CHANGED[@]}"; do
      if [ "$(systemctl is-active "fantasy@$svc")" != "active" ]; then
        warn "fantasy@$svc 没在运行，最近错误："
        journalctl -u "fantasy@$svc" -n 60 --no-pager \
          | grep -E 'Caused by|ERROR|IllegalStateException|Exception' | tail -5 | sed 's/^/      /'
      fi
    done
  fi
else
  echo "    后端未变化，无需重启"
fi

echo
echo "===== 结果 ====="
printf "后端变更: %s\n" "$([ ${#CHANGED[@]} -eq 0 ] && echo '无' || echo "${CHANGED[*]}")"
printf "前端变更: %s\n" "$([ "$WEB_CHANGED" = "1" ] && echo '是' || echo '否')"
echo "----- 服务状态（进程 + 端口）-----"
for svc in "${SERVICES[@]}"; do
  state=$(systemctl is-active "fantasy@$svc")
  if ss -ltn 2>/dev/null | grep -q ":${PORTS[$svc]} "; then
    port=":${PORTS[$svc]} 在听"
  else
    port=":${PORTS[$svc]} 未监听"
  fi
  printf "  fantasy@%-8s %-12s %s\n" "$svc" "$state" "$port"
done
printf "  %-17s %s\n" "nginx" "$(systemctl is-active nginx)"
echo "----- 接口自检 -----"
for u in /api/music/home /api/meta/config; do
  printf "  %-20s %s\n" "$u" "$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1$u")"
done
echo
if [ ${#CHANGED[@]} -eq 0 ] && [ "$WEB_CHANGED" = "0" ]; then
  echo "本次没有任何文件变化（如确认要强制覆盖，加 force 参数）"
fi
