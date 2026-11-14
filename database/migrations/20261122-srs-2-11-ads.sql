-- SRS 2.11 ADM-05 广告发布：类型、预算、投放周期
ALTER TABLE `t_ad_material`
    ADD COLUMN `ad_type` VARCHAR(16) NOT NULL DEFAULT 'REWARD' COMMENT 'REWARD/BANNER/SPLASH' AFTER `weight`,
    ADD COLUMN `budget_coin` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '投放预算（星币，按每次观看 1 星币计；0=不限）' AFTER `ad_type`,
    ADD COLUMN `start_time` DATETIME DEFAULT NULL COMMENT '投放开始时间' AFTER `budget_coin`,
    ADD COLUMN `end_time` DATETIME DEFAULT NULL COMMENT '投放结束时间' AFTER `start_time`;
