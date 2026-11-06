-- SRS VIP-02 四档收听级别 + VIP-03 购买收费歌曲
--
-- 1) music_song 增加 song_level（0 免费/1 会员/2 超级会员/3 收费单曲）与 price_coin（星币）
-- 2) 存量 VIP 专属歌曲（vip_only=1）回填为 song_level=1
-- 3) 新增 t_song_purchase 收费单曲购买记录（同一用户同一首歌唯一）
--
-- 注意：ALTER TABLE 不幂等，请用 scripts\apply-migrations.ps1 执行（自动记录，可重复跑）。
-- 新库由 fantasy-music-service 启动时的 db/schema.sql 自动建，无需本脚本。

USE `fantasy_music`;

ALTER TABLE `music_song`
    ADD COLUMN `song_level` TINYINT         NOT NULL DEFAULT 0
        COMMENT '曲目级别：0 免费/1 会员/2 超级会员/3 收费单曲（SRS song_level）' AFTER `vip_only`,
    ADD COLUMN `price_coin` BIGINT UNSIGNED NOT NULL DEFAULT 0
        COMMENT '收费单曲价格（星币，song_level=3 时有效）' AFTER `song_level`;

UPDATE `music_song` SET `song_level` = 1 WHERE `vip_only` = 1 AND `song_level` = 0;

CREATE TABLE IF NOT EXISTS `t_song_purchase`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '购买人ID',
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `price_coin`  BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '成交价格（星币）',
    `trade_no`    VARCHAR(40)              DEFAULT NULL COMMENT '钱包流水号（t_wallet_tx.biz_no）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_song` (`user_id`, `song_id`),
    KEY `idx_song` (`song_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='收费单曲购买记录';
