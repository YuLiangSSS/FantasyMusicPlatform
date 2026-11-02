-- 2026-11-02：SVC-01 / SVC-03 / SVC-11 新增 5 张表
-- 适用：已有 fantasy_music 库的升级（全新建库直接跑 database/mysql-schema.sql 即可）
-- 说明：全部为新增表，使用 CREATE TABLE IF NOT EXISTS，可重复执行；不改任何现有表/数据。
-- 服务启动时也会通过各自 db/schema.sql 自动建表（spring.sql.init.mode: always），本脚本用于手动升级存量库。

USE `fantasy_music`;

-- SVC-03 播放进度持久化表
CREATE TABLE IF NOT EXISTS `t_play_progress`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`      BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `position_sec` INT             NOT NULL DEFAULT 0 COMMENT '已播放位置(秒)',
    `duration_sec` INT                      DEFAULT NULL COMMENT '歌曲总时长(秒)',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_song` (`user_id`, `song_id`),
    KEY `idx_user_time` (`user_id`, `update_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='播放进度持久化表';

-- SVC-03 歌曲下载记录表
CREATE TABLE IF NOT EXISTS `t_play_download_record`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `expire_time` DATETIME        NOT NULL COMMENT '离线有效期截止时间(VIP 30天/普通7天)',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_song` (`user_id`, `song_id`),
    KEY `idx_expire` (`expire_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='歌曲下载记录表';

-- SVC-01 第三方收款账户绑定表
CREATE TABLE IF NOT EXISTS `t_user_third_account`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `channel`      VARCHAR(20)     NOT NULL COMMENT '收款渠道：ALIPAY/WECHAT/BANK',
    `bank_name`    VARCHAR(64)              DEFAULT NULL COMMENT '开户行（仅银行卡渠道，演示用途）',
    `account_name` VARCHAR(64)     NOT NULL COMMENT '收款人姓名',
    `account_no`   VARCHAR(128)    NOT NULL COMMENT '收款账号（展示时脱敏）',
    `is_default`   TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否默认账户（首个绑定自动设默认）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_channel_account` (`user_id`, `channel`, `account_no`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='第三方收款账户绑定表';

-- SVC-01 后台操作审计日志表
CREATE TABLE IF NOT EXISTS `t_audit_log`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `operator_id`   BIGINT UNSIGNED          DEFAULT NULL COMMENT '操作人用户ID',
    `operator_name` VARCHAR(32)              DEFAULT NULL COMMENT '操作人用户名快照',
    `action`        VARCHAR(40)     NOT NULL COMMENT '动作：BAN_USER/UNBAN_USER/HANDLE_APPEAL/PUBLISH_ANNOUNCEMENT',
    `target_type`   VARCHAR(20)              DEFAULT NULL COMMENT '对象类型：USER/APPEAL/NOTICE',
    `target_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '对象ID',
    `detail`        VARCHAR(500)             DEFAULT NULL COMMENT '操作详情',
    `ip`            VARCHAR(64)              DEFAULT NULL COMMENT '操作来源 IP（尽力记录）',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_operator_time` (`operator_id`, `create_time`),
    KEY `idx_action_time` (`action`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='后台操作审计日志表';

-- SVC-11 每日签到记录表
CREATE TABLE IF NOT EXISTS `t_sign_in_record`
(
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`         BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `sign_date`       DATE            NOT NULL COMMENT '签到日期',
    `reward_coins`    BIGINT          NOT NULL DEFAULT 0 COMMENT '本次奖励星币数',
    `continuous_days` INT             NOT NULL DEFAULT 1 COMMENT '截至当天的连续签到天数',
    `create_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_date` (`user_id`, `sign_date`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='每日签到记录表';
