-- ============================================================
-- SVC-04 歌单与收藏服务：补齐缺失能力
--
-- 补齐内容：
--   1) 歌单收藏关系 pl_playlist_favorite（收藏 / 取消 / 我收藏的歌单）
--   2) t_playlist.favorite_count 冗余收藏数（列表展示用，明细以 pl_playlist_favorite 为准）
--
-- 说明：
--   * 歌单歌曲排序（sort_order）列在 t_playlist_song 里已经存在，本次只补读写接口，无需改表
--   * 本脚本可重复执行：建表用 IF NOT EXISTS，加列用 information_schema 判断
--   * 执行方式：mysql -uroot -pFantasy@2026 fantasy_music < 20261102-svc04-playlist-favorite.sql
-- ============================================================

CREATE TABLE IF NOT EXISTS `pl_playlist_favorite`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '收藏人ID',
    `playlist_id` BIGINT UNSIGNED NOT NULL COMMENT '被收藏歌单ID',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_playlist` (`user_id`, `playlist_id`),
    KEY `idx_playlist` (`playlist_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌单收藏关系';

DROP PROCEDURE IF EXISTS `fantasy_add_playlist_favorite_count`;

DELIMITER $$

CREATE PROCEDURE `fantasy_add_playlist_favorite_count`()
BEGIN
    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = DATABASE()
                    AND TABLE_NAME = 't_playlist'
                    AND COLUMN_NAME = 'favorite_count') THEN
        ALTER TABLE `t_playlist`
            ADD COLUMN `favorite_count` BIGINT UNSIGNED NOT NULL DEFAULT 0
                COMMENT '收藏数（冗余计数，明细见 pl_playlist_favorite）' AFTER `song_count`;
    END IF;
END$$

DELIMITER ;

CALL `fantasy_add_playlist_favorite_count`();
DROP PROCEDURE IF EXISTS `fantasy_add_playlist_favorite_count`;

-- 老数据回填：按明细表重算一次收藏数（新装环境为空表，无副作用）
UPDATE `t_playlist` p
SET p.`favorite_count` = (SELECT COUNT(*)
                          FROM `pl_playlist_favorite` f
                          WHERE f.`playlist_id` = p.`id`);
