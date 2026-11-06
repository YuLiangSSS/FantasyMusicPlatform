-- 2026-11-04 一起听歌房间（3 张新表）
--
-- 背景：好友之间可以创建房间一起听歌，房主换歌/控制播放，成员跟随同步；
-- 好友加入时房间内会收到「XXX 加入了房间」的提示。
--
-- 执行（本机，推荐用脚本，自动记录到 schema_migrations、可重复执行）：
--   powershell -ExecutionPolicy Bypass -File scripts\apply-migrations.ps1
--
-- 说明：
--   * 纯新增表，可重复执行；服务启动时 schema.sql 也会自动建这三张表。
--   * 房间只保留「当前状态」，不做历史回放；房间关闭后成员记录会被清空。

CREATE TABLE IF NOT EXISTS `t_listen_room`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_no`      VARCHAR(8)      NOT NULL COMMENT '房间号（6 位数字，可分享）',
    `owner_id`     BIGINT UNSIGNED NOT NULL COMMENT '房主',
    `title`        VARCHAR(40)     NOT NULL COMMENT '房间标题',
    `song_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '当前一起听的歌曲ID',
    `playing`      TINYINT         NOT NULL DEFAULT 0 COMMENT '1 播放中 / 0 暂停',
    `position_sec` INT             NOT NULL DEFAULT 0 COMMENT '上报进度（秒）',
    `state_time`   DATETIME                 DEFAULT NULL COMMENT '进度对应的时间点',
    `status`       VARCHAR(16)     NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_room_no` (`room_no`),
    KEY `idx_owner_status` (`owner_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='一起听歌房间';

CREATE TABLE IF NOT EXISTS `t_listen_room_member`
(
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`          BIGINT UNSIGNED NOT NULL,
    `user_id`          BIGINT UNSIGNED NOT NULL,
    `join_time`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `last_active_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近轮询时间（超时视为离开）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_room_user` (`room_id`, `user_id`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='一起听歌房间成员';

CREATE TABLE IF NOT EXISTS `t_listen_room_event`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`     BIGINT UNSIGNED NOT NULL,
    `user_id`     BIGINT UNSIGNED          DEFAULT NULL,
    `action`      VARCHAR(16)     NOT NULL COMMENT 'JOIN/LEAVE/SONG/INVITE/CLOSE',
    `detail`      VARCHAR(120)             DEFAULT NULL COMMENT '提示文案',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_room_id` (`room_id`, `id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='一起听歌房间事件';
