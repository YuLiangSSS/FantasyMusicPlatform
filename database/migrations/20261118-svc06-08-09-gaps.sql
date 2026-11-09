-- 2026-11-18 SVC-06 / SVC-08 / SVC-09 补齐：退款单、私信会话、房间人数上限
--
-- 背景：对照《软件需求规格说明书》12 个微服务的归属表，
--   SVC-06 交易支付服务缺「退款与对账」→ 新增 t_pay_refund；
--   SVC-08 社交互动服务缺 sess 会话表 → 新增 t_social_session；
--   SVC-09 一起听实时服务缺「人数控制」→ t_listen_room 增加 member_limit。
--
-- 执行：scripts\apply-migrations.ps1（服务器由 push-update 自动执行）

CREATE TABLE IF NOT EXISTS `t_pay_refund`
(
    `id`                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `refund_no`         VARCHAR(40)     NOT NULL COMMENT '退款单号',
    `order_no`          VARCHAR(40)     NOT NULL COMMENT '原充值单号',
    `user_id`           BIGINT UNSIGNED NOT NULL,
    `channel`           VARCHAR(16)     NOT NULL COMMENT 'ALIPAY / WXPAY / MOCK',
    `amount`            DECIMAL(10, 2)  NOT NULL COMMENT '退款金额（元）',
    `coins`             BIGINT UNSIGNED NOT NULL COMMENT '扣回的星币',
    `reason`            VARCHAR(200)             DEFAULT NULL COMMENT '退款原因',
    `status`            VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SUCCESS/FAILED',
    `channel_refund_no` VARCHAR(64)              DEFAULT NULL COMMENT '渠道退款单号',
    `operator_id`       BIGINT UNSIGNED          DEFAULT NULL COMMENT '发起人（用户本人或管理员）',
    `admin_refund`      TINYINT         NOT NULL DEFAULT 0 COMMENT '1=管理员代退（忽略 7 天与余额校验）',
    `message`           VARCHAR(200)             DEFAULT NULL COMMENT '失败原因/渠道返回',
    `refund_time`       DATETIME                 DEFAULT NULL,
    `create_time`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_refund_no` (`refund_no`),
    KEY `idx_order_no` (`order_no`),
    KEY `idx_user_time` (`user_id`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='交易退款单（pay_refund）';

CREATE TABLE IF NOT EXISTS `t_social_session`
(
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`         BIGINT UNSIGNED NOT NULL COMMENT '会话归属人',
    `peer_id`         BIGINT UNSIGNED NOT NULL COMMENT '对话方',
    `last_message_id` BIGINT UNSIGNED          DEFAULT NULL,
    `last_content`    VARCHAR(120)             DEFAULT NULL COMMENT '最后一条消息摘要',
    `last_from_me`    TINYINT         NOT NULL DEFAULT 0 COMMENT '1=最后一条是我发的',
    `last_time`       DATETIME                 DEFAULT NULL,
    `unread`          INT             NOT NULL DEFAULT 0 COMMENT '未读数',
    `pinned`          TINYINT         NOT NULL DEFAULT 0 COMMENT '置顶',
    `muted`           TINYINT         NOT NULL DEFAULT 0 COMMENT '免打扰',
    `create_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_peer` (`user_id`, `peer_id`),
    KEY `idx_user_time` (`user_id`, `last_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='私信会话（soc_chat_session）';

-- 房间人数上限：房主可在 2~12 之间调整
ALTER TABLE `t_listen_room`
    ADD COLUMN `member_limit` INT NOT NULL DEFAULT 12 COMMENT '房间人数上限（房主可调，2~12）' AFTER `status`;
