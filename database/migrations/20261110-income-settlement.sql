-- SRS SET-02 收益提现 / SET-03 收益分成结算
--
-- 账务模型（全部以星币计）：
--   * 打赏（t_tip）与收费单曲分成（t_song_purchase，歌手 70%）实时写入 t_singer_income，状态 PENDING；
--   * 管理员按账期执行结算（scripts/apply-migrations 之后调用 POST /api/music/admin/settlement/run），
--     该账期 PENDING → SETTLED，此后才可提现；
--   * 提现只允许 1000 / 5000 / 10000 星币三档（折算 7 / 40 / 90 元），
--     申请即占用额度（t_withdraw_apply PENDING），后台打款转 PAID、驳回转 REJECTED 释放额度。
--
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS）；新库由 fantasy-music-service
-- 启动时的 db/schema.sql 自动建。

USE `fantasy_music`;

CREATE TABLE IF NOT EXISTS `t_singer_income`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `singer_id`    BIGINT UNSIGNED NOT NULL COMMENT '收益归属歌手ID',
    `biz_type`     VARCHAR(16)     NOT NULL COMMENT '收入来源：TIP 打赏 / PURCHASE 收费单曲分成',
    `biz_no`       VARCHAR(40)              DEFAULT NULL COMMENT '业务流水号（钱包流水号，幂等去重）',
    `coins`        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '收入星币数',
    `status`       VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待结算/SETTLED 已结算/WITHDRAWN 已提现',
    `bill_month`   VARCHAR(7)      NOT NULL COMMENT '账期 yyyy-MM',
    `settle_batch` VARCHAR(32)              DEFAULT NULL COMMENT '结算批次号',
    `settle_time`  DATETIME                 DEFAULT NULL COMMENT '结算时间',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_singer_month` (`singer_id`, `bill_month`),
    KEY `idx_status_month` (`status`, `bill_month`),
    KEY `idx_biz_no` (`biz_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌手收益账单';

CREATE TABLE IF NOT EXISTS `t_withdraw_apply`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '申请人（歌手账号）',
    `singer_id`    BIGINT UNSIGNED NOT NULL COMMENT '收益归属歌手ID',
    `coins`        BIGINT UNSIGNED NOT NULL COMMENT '提现星币数（1000/5000/10000）',
    `amount_yuan`  BIGINT UNSIGNED NOT NULL COMMENT '折算人民币（元）',
    `status`       VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待打款/PAID 已打款/REJECTED 已驳回',
    `channel`      VARCHAR(16)              DEFAULT NULL COMMENT 'ALIPAY/WXPAY/BANK',
    `account`      VARCHAR(120)             DEFAULT NULL COMMENT '收款账户快照',
    `note`         VARCHAR(200)             DEFAULT NULL COMMENT '处理备注',
    `operator_id`  BIGINT UNSIGNED          DEFAULT NULL COMMENT '处理人（管理员）',
    `handle_time`  DATETIME                 DEFAULT NULL COMMENT '处理时间',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_singer_time` (`singer_id`, `create_time`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='收益提现申请';
