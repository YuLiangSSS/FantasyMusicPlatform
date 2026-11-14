-- SRS 2.9 创作者中心 / 2.12 消息与签到：补齐字段
-- 1) 消息逻辑删除（MSG-01）
ALTER TABLE `t_notification`
    ADD COLUMN `is_deleted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否已删除（逻辑删除）' AFTER `is_read`;

-- 2) 每首歌试听时长（CRE-04）
ALTER TABLE `music_song`
    ADD COLUMN `free_trial_seconds` INT NOT NULL DEFAULT 30 COMMENT '每首歌试听时长（秒，默认 30）' AFTER `price_coin`;

-- 3) 推广委托投放起止日期（CRE-06）
ALTER TABLE `t_promotion_apply`
    ADD COLUMN `start_date` DATE DEFAULT NULL COMMENT '投放开始日期' AFTER `trade_no`,
    ADD COLUMN `end_date` DATE DEFAULT NULL COMMENT '投放结束日期' AFTER `start_date`;
