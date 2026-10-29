#!/bin/bash
# 首次启动且 MySQL 数据目录为空时自动执行（官方镜像只会在初始化时跑一次）。
# 作用：建业务库 + 建专用应用账号，避免服务端直接用 root 连接。
set -euo pipefail

mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<-EOSQL
	CREATE DATABASE IF NOT EXISTS \`fantasy_music\`
	  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
	CREATE USER IF NOT EXISTS 'fantasy'@'%' IDENTIFIED BY '${MYSQL_PASSWORD}';
	GRANT ALL PRIVILEGES ON \`fantasy_music\`.* TO 'fantasy'@'%';
	FLUSH PRIVILEGES;
EOSQL

echo "[init] fantasy_music 库与应用账号已创建"
