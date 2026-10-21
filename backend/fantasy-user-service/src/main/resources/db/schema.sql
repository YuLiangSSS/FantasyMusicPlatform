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
