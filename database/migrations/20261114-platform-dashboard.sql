-- SRS ADM-01 平台数据看板
--
-- 日统计快照：每次打开看板 / 手动刷新时 upsert 当天一行（新增用户、活跃用户、
-- 播放次数、充值收入、会员收入、打赏星币、收费单曲成交笔数），
-- 看板趋势直接读最近 7 天快照，避免每次对流水表做全量聚合。
--
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS）；新库由 fantasy-user-service
-- 启动时的 db/schema.sql 自动建。

USE `fantasy_music`;

CREATE TABLE IF NOT EXISTS `t_stat_daily`
(
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `stat_date`        DATE            NOT NULL COMMENT '统计日期',
    `new_users`        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '新增用户',
    `active_users`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '活跃用户（当天有播放）',
    `play_count`       BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '播放次数',
    `recharge_amount`  DECIMAL(10, 2)  NOT NULL DEFAULT 0 COMMENT '星币充值收入（元）',
    `vip_amount`       DECIMAL(10, 2)  NOT NULL DEFAULT 0 COMMENT '会员订单收入（元）',
    `tip_coins`        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '打赏总额（星币）',
    `purchase_count`   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '收费单曲成交笔数',
    `create_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_stat_date` (`stat_date`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='平台日统计快照';
