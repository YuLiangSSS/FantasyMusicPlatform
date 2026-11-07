#!/usr/bin/env bash
# 幻乐 Fantasy Music — 服务器端数据库结构迁移（由 scripts/push-update.ps1 自动调用）
#
# 为什么需要它：CREATE TABLE IF NOT EXISTS 只建表、不给已有表加字段，
# 而发版只覆盖 jar / 前端，不会动数据库结构 —— 少了这一步就会出现
# 「Unknown column xxx」→ 接口 500「服务器开小差了」。
#
# 用法（服务器上）：
#   bash /root/apply-migrations.sh /opt/fantasy/migrations          # 执行待执行的迁移
#   bash /root/apply-migrations.sh /opt/fantasy/migrations --dry-run # 只看待执行列表
#   SKIP_BACKUP=1 bash /root/apply-migrations.sh /opt/fantasy/migrations
#
# 机制：
#   * 执行过的文件记录在 fantasy_music.schema_migrations(version)，不会重复执行；
#   * 执行前默认用 mysqldump 备份到 /root/backup-before-migrate-<时间>.sql；
#   * 任何一步失败立即退出并打印是哪个文件，不会继续往下跑。

set -uo pipefail

MIG_DIR="${1:-/opt/fantasy/migrations}"
SHIFT_ARGS="${2:-}"
ENV_FILE="/opt/fantasy/fantasy.env"
DB_NAME="fantasy_music"

log() { echo ">> $*"; }
ok() { echo "  [OK] $*"; }
warn() { echo "  [!] $*"; }

if [ ! -f "$ENV_FILE" ]; then
  echo "找不到 $ENV_FILE（数据库连接信息），无法执行迁移" >&2
  exit 1
fi

set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

MYSQL_USER="${SPRING_DATASOURCE_USERNAME:-fantasy}"
export MYSQL_PWD="${SPRING_DATASOURCE_PASSWORD:-}"
MYSQL="mysql -u$MYSQL_USER --default-character-set=utf8mb4"

if ! $MYSQL -N -e "SELECT 1" "$DB_NAME" >/dev/null 2>&1; then
  echo "无法连接 MySQL（$DB_NAME），检查 $ENV_FILE 里的 SPRING_DATASOURCE_*" >&2
  exit 1
fi

$MYSQL "$DB_NAME" -e "CREATE TABLE IF NOT EXISTS \`schema_migrations\` (
  \`version\` VARCHAR(190) NOT NULL,
  \`applied_at\` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (\`version\`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已执行的数据库结构迁移';" || {
  echo "创建 schema_migrations 失败" >&2
  exit 1
}

if [ ! -d "$MIG_DIR" ]; then
  warn "迁移目录不存在：$MIG_DIR（跳过）"
  exit 0
fi

APPLIED_FILE=$(mktemp)
$MYSQL -N "$DB_NAME" -e "SELECT version FROM schema_migrations" >"$APPLIED_FILE" 2>/dev/null

PENDING=()
while IFS= read -r f; do
  [ -n "$f" ] || continue
  name=$(basename "$f")
  if [ "$SHIFT_ARGS" = "--force" ] || ! grep -qxF "$name" "$APPLIED_FILE"; then
    PENDING+=("$f")
  fi
done < <(find "$MIG_DIR" -maxdepth 1 -type f -name '*.sql' | sort)

if [ ${#PENDING[@]} -eq 0 ]; then
  ok "数据库结构已是最新（$(wc -l <"$APPLIED_FILE" | tr -d ' ') 个迁移已执行）"
  rm -f "$APPLIED_FILE"
  exit 0
fi

log "待执行迁移 ${#PENDING[@]} 个："
for f in "${PENDING[@]}"; do echo "    - $(basename "$f")"; done

if [ "$SHIFT_ARGS" = "--dry-run" ]; then
  echo "    （--dry-run：只列出，不执行）"
  rm -f "$APPLIED_FILE"
  exit 0
fi

if [ "${SKIP_BACKUP:-0}" != "1" ]; then
  BACKUP="/root/backup-before-migrate-$(date +%Y%m%d-%H%M%S).sql"
  log "备份数据库到 $BACKUP"
  if mysqldump --no-tablespaces -u"$MYSQL_USER" "$DB_NAME" >"$BACKUP" 2>/dev/null; then
    ok "备份完成（$(du -h "$BACKUP" | awk '{print $1}')）"
  else
    echo "备份失败，迁移中止（确认无误可加 SKIP_BACKUP=1 重跑）" >&2
    rm -f "$APPLIED_FILE"
    exit 1
  fi
fi

for f in "${PENDING[@]}"; do
  name=$(basename "$f")
  log "执行 $name"
  ERR_OUT=$($MYSQL "$DB_NAME" <"$f" 2>&1)
  code=$?
  if [ $code -ne 0 ]; then
    # 老库可能结构已经是新的、只是没记录（本脚本第一次在服务器上跑时就是这种情况）：
    # 「Duplicate column / Duplicate key / already exists」说明这条其实早就生效了，直接补记录。
    if echo "$ERR_OUT" | grep -qE "Duplicate column name|Duplicate key name|already exists|Duplicate entry"; then
      warn "$name 的目标结构已存在，按「已执行」记录"
      ERR_OUT=""
    else
      echo "$ERR_OUT" | sed 's/^/      /' >&2
      echo "  [FAIL] $name 执行失败，后续迁移已跳过。库已备份，修好后重跑本脚本即可（已执行的会跳过）。" >&2
      rm -f "$APPLIED_FILE"
      exit 1
    fi
  fi
  esc=$(printf "%s" "$name" | sed "s/'/''/g")
  $MYSQL "$DB_NAME" -e "INSERT INTO schema_migrations (version) VALUES ('$esc') ON DUPLICATE KEY UPDATE applied_at = CURRENT_TIMESTAMP;"
  ok "$name"
done

rm -f "$APPLIED_FILE"
ok "迁移完成，共 ${#PENDING[@]} 个"
