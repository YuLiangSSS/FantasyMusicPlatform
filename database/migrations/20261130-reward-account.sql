-- SRS 2.12 / SET-02：签到收益与提现独立记账，不再混入星币钱包
-- 1) t_reward_account：普通用户的签到收益账户（余额 / 累计获得），与 t_wallet 完全分离；
-- 2) t_reward_tx：签到收益流水（签到入账 / 提现扣减）；
-- 3) t_coin_order 增加 account_type，提现单标记资金来源（REWARD=签到收益账户）。
CREATE TABLE IF NOT EXISTS `t_reward_account`
(
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `balance`      BIGINT          NOT NULL DEFAULT 0 COMMENT '签到收益余额（星币）',
    `total_earned` BIGINT          NOT NULL DEFAULT 0 COMMENT '累计获得（星币）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户签到收益账户（与星币钱包分离）';

CREATE TABLE IF NOT EXISTS `t_reward_tx`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `type`          VARCHAR(16)     NOT NULL COMMENT 'SIGNIN 签到入账 / WITHDRAW 提现扣减',
    `coins`         BIGINT          NOT NULL COMMENT '变动星币数（入账为正、提现为负）',
    `balance_after` BIGINT          NOT NULL DEFAULT 0 COMMENT '变动后签到收益余额',
    `biz_no`        VARCHAR(40)              DEFAULT NULL COMMENT '业务流水号（签到按用户+日期幂等）',
    `remark`        VARCHAR(200)             DEFAULT NULL COMMENT '说明',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `create_time`),
    KEY `idx_biz_no` (`biz_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='签到收益流水';

ALTER TABLE `t_coin_order`
    ADD COLUMN `account_type` VARCHAR(16) NOT NULL DEFAULT 'WALLET' COMMENT '资金来源：WALLET 星币钱包 / REWARD 签到收益' AFTER `type`;
