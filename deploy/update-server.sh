#!/bin/bash
# 幻乐 Fantasy Music — 服务器端增量更新脚本
#
# 用法（由本机 scripts/push-update.ps1 自动调用）：
#   bash update-server.sh /root/fantasy-update.tar.gz          # 只应用变化的部分
#   bash update-server.sh /root/fantasy-update.tar.gz force    # 强制覆盖并重启全部
#
# 逻辑：
#   1. 解压到临时目录
#   2. 逐个 jar 比对 sha256，只覆盖变化的，并记录需要重启的服务
#   3. 前端目录整体哈希比对，变化才替换（静态文件，无需重启）
#   4. 按 user → music → library → gateway 顺序重启受影响的服务
#   5. 轮询接口直到 200，打印结果
#
# 前提：已用 deploy/deploy-native-ubuntu.sh 部署过（/opt/fantasy + systemd 单元）
set -uo pipefail

APP=/opt/fantasy
PAYLOAD="${1:-/root/fantasy-update.tar.gz}"
MODE="${2:-}"
SERVICES=(user music library gateway)

ok()   { printf '\033[32m  ✓\033[0m %s\n' "$*"; }
warn() { printf '\033[33m  ! \033[0m %s\n' "$*"; }
log()  { printf '\n\033[36m[%s]\033[0m %s\n' "$(date +%H:%M:%S)" "$*"; }

[ -d "$APP" ] || { echo "找不到 $APP，请先用 deploy-native-ubuntu.sh 部署" >&2; exit 1; }
[ -f "$PAYLOAD" ] || { echo "找不到更新包 $PAYLOAD" >&2; exit 1; }

STAGE=$(mktemp -d /tmp/fantasy-update.XXXXXX) || exit 1
trap 'rm -rf "$STAGE"' EXIT

log "1/4 解压更新包"
tar xzf "$PAYLOAD" -C "$STAGE" || { echo "解压失败" >&2; exit 1; }
ok "解压完成：$(du -sh "$STAGE" | awk '{print $1}')"

log "2/4 比对后端 jar"
CHANGED=()
for svc in "${SERVICES[@]}"; do
  src="$STAGE/jars/$svc.jar"
  [ -f "$src" ] || continue
  dst="$APP/jars/$svc.jar"
  h_new=$(sha256sum "$src" | awk '{print $1}')
  if [ -f "$dst" ]; then
    h_old=$(sha256sum "$dst" | awk '{print $1}')
  else
    h_old="missing"
  fi
  if [ "$h_new" != "$h_old" ] || [ "$MODE" = "force" ]; then
    cp -f "$src" "$dst"
    CHANGED+=("$svc")
    ok "更新 $svc.jar（$(du -h "$src" | awk '{print $1}')）"
  else
    echo "    $svc.jar 未变化"
  fi
done

log "3/4 比对前端静态文件"
WEB_CHANGED=0
if [ -d "$STAGE/web" ]; then
  hash_dir() {
    ( cd "$1" 2>/dev/null && find . -type f -print0 | sort -z | xargs -0 sha256sum 2>/dev/null | sha256sum | awk '{print $1}' )
  }
  h_old=$(hash_dir "$APP/web")
  h_new=$(hash_dir "$STAGE/web")
  if [ "$h_old" != "$h_new" ] || [ "$MODE" = "force" ]; then
    mkdir -p "$APP/web"
    find "$APP/web" -mindepth 1 -delete 2>/dev/null
    cp -rf "$STAGE/web/." "$APP/web/"
    WEB_CHANGED=1
    ok "已替换前端文件（$(find "$APP/web" -type f | wc -l) 个）"
  else
    echo "    前端未变化"
  fi
else
  echo "    更新包里没有 web/，跳过"
fi

log "4/4 重启受影响的服务"
if [ ${#CHANGED[@]} -eq 0 ]; then
  ok "后端无需重启"
else
  for svc in "${SERVICES[@]}"; do
    for c in "${CHANGED[@]}"; do
      if [ "$c" = "$svc" ]; then
        systemctl restart "fantasy@$svc"
        ok "已重启 fantasy@$svc"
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
    warn "接口 120 秒内未恢复，检查日志：journalctl -u fantasy@<服务名> -n 100"
  fi
fi

echo
echo "===== 结果 ====="
printf "后端变更: %s\n" "$([ ${#CHANGED[@]} -eq 0 ] && echo '无' || echo "${CHANGED[*]}")"
printf "前端变更: %s\n" "$([ "$WEB_CHANGED" = "1" ] && echo '是' || echo '否')"
echo "----- 服务状态 -----"
for svc in "${SERVICES[@]}"; do printf "  fantasy@%-8s %s\n" "$svc" "$(systemctl is-active "fantasy@$svc")"; done
printf "  %-17s %s\n" "nginx" "$(systemctl is-active nginx)"
echo "----- 接口自检 -----"
for u in /api/music/home /api/meta/config; do
  printf "  %-20s %s\n" "$u" "$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1$u")"
done
echo
if [ ${#CHANGED[@]} -eq 0 ] && [ "$WEB_CHANGED" = "0" ]; then
  echo "本次没有任何文件变化（如确认要强制覆盖，加 force 参数）"
fi
