-- SRS 2.12 UC-MSG-02 每日签到：签到风控留痕与奖励对账字段
--
-- 背景：签到原本每天固定 +10 星币，只记录 reward_coins。按需求说明书补上
-- 「签到 IP」与「奖励流水号」两个字段，方便风控复核和星币流水对账：
--   * sign_ip         网关透传的 X-Forwarded-For / X-Real-IP，直连时退化为 remoteAddr；
--   * reward_trans_no 奖励对应的星币流水号（t_wallet_tx.biz_no = SIGNIN-<日期>-<用户ID>），
--                     当天无奖励时为 NULL。
--
-- 执行（一次性）：
--   scripts\apply-migrations.ps1
--   （或手工：mysql> USE fantasy_music; SOURCE database/migrations/20261116-signin-calendar.sql;）
--
-- 说明：ALTER 不幂等，请用 scripts\apply-migrations.ps1 执行（会记录到 schema_migrations）。

ALTER TABLE `t_sign_in_record`
    ADD COLUMN `sign_ip` VARCHAR(64) DEFAULT NULL
        COMMENT '签到来源 IP（风控留痕）'
        AFTER `continuous_days`,
    ADD COLUMN `reward_trans_no` VARCHAR(64) DEFAULT NULL
        COMMENT '奖励星币流水号（t_wallet_tx.biz_no）'
        AFTER `sign_ip`;

-- 存量数据只补展示口径注释，不改历史奖励金额（历史记录当时就是每天 10 星币）。
ALTER TABLE `t_sign_in_record`
    MODIFY COLUMN `reward_coins` BIGINT NOT NULL DEFAULT 0
        COMMENT '本次奖励星币数（基础奖励 + 连续签到达标奖励）';

-- 自检：
-- SELECT id, user_id, sign_date, reward_coins, continuous_days, sign_ip, reward_trans_no
-- FROM t_sign_in_record ORDER BY id DESC LIMIT 20;
