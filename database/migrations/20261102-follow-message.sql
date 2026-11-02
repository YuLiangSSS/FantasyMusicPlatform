-- ============================================================
-- 关注 / 好友 / 私信
--
-- 规则：
--   * 关注是单向的；A 关注 B 且 B 也关注 A ⇒ 好友（互关）
--   * 好友之间私信无限制
--   * 非好友（单关或没关注）：只有当会话里最后一条消息是对方发的（即对方已回复）时才能再发一条，
--     也就是「陌生人只能发一条，等对方回复后才能再发」
-- ============================================================

CREATE TABLE IF NOT EXISTS `t_user_follow`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '关注者',
    `target_id`   BIGINT UNSIGNED NOT NULL COMMENT '被关注者',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_follow` (`user_id`, `target_id`),
    KEY `idx_target` (`target_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='用户关注关系';

CREATE TABLE IF NOT EXISTS `t_social_message`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `from_id`     BIGINT UNSIGNED NOT NULL COMMENT '发送者',
    `to_id`       BIGINT UNSIGNED NOT NULL COMMENT '接收者',
    `content`     VARCHAR(500)    NOT NULL COMMENT '私信内容',
    `read_flag`   TINYINT         NOT NULL DEFAULT 0 COMMENT '0 未读 / 1 已读',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_conv` (`from_id`, `to_id`, `id`),
    KEY `idx_to_read` (`to_id`, `read_flag`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='用户私信';
