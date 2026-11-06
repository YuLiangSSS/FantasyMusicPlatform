-- SRS SET-01 打赏歌手
--
-- 打赏用星币结算：买家星币由 user-service 钱包扣（t_wallet_tx 留流水），
-- 本表记录打赏关系，歌手累计收入在创作者中心看板汇总，后续接收益结算（SET-03）。
--
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS）；新库由 fantasy-music-service
-- 启动时的 db/schema.sql 自动建。

USE `fantasy_music`;

CREATE TABLE IF NOT EXISTS `t_tip`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `from_user_id` BIGINT UNSIGNED NOT NULL COMMENT '打赏人ID',
    `singer_id`    BIGINT UNSIGNED NOT NULL COMMENT '被打赏歌手ID（cre_singer_info.id）',
    `song_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '关联歌曲ID（可选）',
    `coins`        BIGINT UNSIGNED NOT NULL COMMENT '打赏星币数',
    `remark`       VARCHAR(200)             DEFAULT NULL COMMENT '留言',
    `trade_no`     VARCHAR(40)              DEFAULT NULL COMMENT '钱包流水号（t_wallet_tx.biz_no）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_singer_time` (`singer_id`, `create_time`),
    KEY `idx_from_time` (`from_user_id`, `create_time`),
    KEY `idx_song` (`song_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='打赏歌手记录';
