-- ============================================================
-- 星币（平台代币）：1 元 = 100 星币，可充值（支付宝/微信）/ 提现 / 支付 VIP
--
-- 设计要点：
--   * t_wallet           一人一行，只存余额；所有变动都写流水，余额与流水同事务
--   * t_wallet_tx        流水（充值/消费/提现/退款），biz_no 关联订单号，便于对账
--   * t_coin_order       充值单 / 提现单（type 区分），金额与星币都落库
-- 说明：金额用 DECIMAL(10,2)（元），星币用 BIGINT（1 元 = 100 星币，等价于“分”）
-- ============================================================

CREATE TABLE IF NOT EXISTS `t_wallet`
(
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `balance`     BIGINT          NOT NULL DEFAULT 0 COMMENT '星币余额',
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='星币钱包';

CREATE TABLE IF NOT EXISTS `t_wallet_tx`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `change_type`   VARCHAR(20)     NOT NULL COMMENT 'RECHARGE/SPEND/WITHDRAW/REFUND',
    `coins`         BIGINT          NOT NULL COMMENT '变动星币数（正数入账，负数出账）',
    `balance_after` BIGINT          NOT NULL COMMENT '变动后余额',
    `biz_no`        VARCHAR(40)              DEFAULT NULL COMMENT '关联订单号',
    `remark`        VARCHAR(100)             DEFAULT NULL COMMENT '备注',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='星币流水';

CREATE TABLE IF NOT EXISTS `t_coin_order`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `order_no`    VARCHAR(40)     NOT NULL COMMENT '订单号（COIN 前缀=充值，WD 前缀=提现）',
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `type`        VARCHAR(20)     NOT NULL COMMENT 'RECHARGE/WITHDRAW',
    `coins`       BIGINT          NOT NULL COMMENT '星币数量',
    `amount`      DECIMAL(10, 2)  NOT NULL COMMENT '对应金额（元，1 元 = 100 星币）',
    `status`      VARCHAR(20)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/CANCELLED',
    `channel`     VARCHAR(20)              DEFAULT NULL COMMENT 'ALIPAY/WXPAY(MOCK 表示模拟)',
    `trade_no`    VARCHAR(64)              DEFAULT NULL COMMENT '第三方交易号',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `pay_time`    DATETIME                 DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='星币充值/提现订单';
