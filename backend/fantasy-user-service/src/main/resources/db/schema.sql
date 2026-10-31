-- 幻乐 Fantasy Music：用户数据表（MySQL）
CREATE TABLE IF NOT EXISTS `t_user`
(
    `id`                   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    `username`             VARCHAR(32)     NOT NULL COMMENT '用户名',
    `password`             VARCHAR(100)    NOT NULL COMMENT 'BCrypt 密码',
    `nickname`             VARCHAR(32)     NOT NULL COMMENT '昵称',
    `avatar_url`           VARCHAR(255)             DEFAULT NULL COMMENT '头像',
    `signature`            VARCHAR(200)             DEFAULT NULL COMMENT '个性签名',
    `gender`               VARCHAR(10)     NOT NULL DEFAULT 'UNKNOWN' COMMENT 'MALE/FEMALE/UNKNOWN',
    `birthday`             DATE                     DEFAULT NULL COMMENT '生日',
    `email`                VARCHAR(100)             DEFAULT NULL COMMENT '邮箱',
    `phone`                VARCHAR(20)              DEFAULT NULL COMMENT '手机号',
    `role`                 VARCHAR(20)     NOT NULL DEFAULT 'USER' COMMENT 'USER/ADMIN',
    `status`               VARCHAR(20)     NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/BANNED/PERMANENT_BANNED',
    `ban_end_time`         DATETIME                 DEFAULT NULL COMMENT '解封时间',
    `warning_count`        INT             NOT NULL DEFAULT 0 COMMENT '违规警告次数',
    `vip_type`             VARCHAR(20)     NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/EXPERIENCE/VIP',
    `vip_expire_time`      DATETIME                 DEFAULT NULL COMMENT 'VIP 到期时间',
    `current_player_skin`  BIGINT                   DEFAULT NULL COMMENT '当前播放器装扮',
    `current_profile_skin` BIGINT                   DEFAULT NULL COMMENT '当前主页装扮',
    `create_time`          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`),
    UNIQUE KEY `uk_email` (`email`),
    UNIQUE KEY `uk_phone` (`phone`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户表';

-- VIP 会员订单表（VIP 会员与模拟支付体系）
CREATE TABLE IF NOT EXISTS `t_vip_order`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `order_no`    VARCHAR(40)     NOT NULL COMMENT '订单号',
    `user_id`     BIGINT UNSIGNED NOT NULL,
    `plan_id`     BIGINT          NOT NULL,
    `plan_name`   VARCHAR(40)     NOT NULL,
    `days`        INT             NOT NULL,
    `price`       DECIMAL(10, 2)  NOT NULL,
    `status`      VARCHAR(20)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/CANCELLED',
    `pay_method`  VARCHAR(20)              DEFAULT NULL COMMENT 'MOCK/ALIPAY/WXPAY',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `pay_time`    DATETIME                 DEFAULT NULL,
    `trade_no`    VARCHAR(64)              DEFAULT NULL COMMENT '第三方交易号（支付宝 trade_no / 微信 transaction_id）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='VIP 订单表';

-- 消息通知偏好（后续「消息接收管理」故事使用）
CREATE TABLE IF NOT EXISTS `t_user_settings`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL,
    `notify_comment` TINYINT(1)     NOT NULL DEFAULT 1,
    `notify_like`   TINYINT(1)      NOT NULL DEFAULT 1,
    `notify_follow` TINYINT(1)      NOT NULL DEFAULT 1,
    `notify_msg`    TINYINT(1)      NOT NULL DEFAULT 1,
    `notify_system` TINYINT(1)      NOT NULL DEFAULT 1,
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户设置表';

-- 永久封禁申诉（申诉系统）
CREATE TABLE IF NOT EXISTS `t_appeal`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL COMMENT '申诉用户ID',
    `ban_reason`    VARCHAR(200)             DEFAULT NULL COMMENT '封禁原因快照（提交时记录）',
    `reason`        VARCHAR(500)   NOT NULL COMMENT '申诉理由（10-500 字）',
    `evidence_urls` VARCHAR(1000)            DEFAULT NULL COMMENT '凭证图片URL（JSON 数组，最多 3 张）',
    `status`        VARCHAR(20)    NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    `reject_reason` VARCHAR(200)            DEFAULT NULL COMMENT '驳回理由',
    `handler_id`    BIGINT UNSIGNED          DEFAULT NULL COMMENT '处理人（管理员）ID',
    `handle_time`   DATETIME                 DEFAULT NULL COMMENT '处理时间',
    `create_time`   DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`   DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user` (`user_id`),
    KEY `idx_status_time` (`status`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='封禁申诉表';

-- ============================================================
-- 演示管理员账号（幂等：uk_username 唯一键 + INSERT IGNORE）
-- 账号 admin / 密码 admin123456（BCrypt），role=ADMIN
-- ============================================================
INSERT IGNORE INTO `t_user`
  (`username`, `password`, `nickname`, `gender`, `email`, `role`, `status`, `warning_count`, `vip_type`, `create_time`, `update_time`)
VALUES
  ('admin', '$2a$10$05z1Jt8KLLG8dq8DuiBL4ejaCbbliGsluw00itKkhG7AA6Jq8TRDO', '平台管理员', 'UNKNOWN', 'admin@demo.fm', 'ADMIN', 'NORMAL', 0, 'NORMAL', NOW(), NOW());
