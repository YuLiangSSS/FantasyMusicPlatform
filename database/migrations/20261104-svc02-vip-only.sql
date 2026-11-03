-- ============================================================
-- SVC-02 曲库：补 VIP 专属标记（vip_only）
--
-- 背景：
--   * Redis 读模型 SongVO 已有 vipOnly 字段（SVC-03 播放权益用），
--     但曲库后台没有对应列，导致后台编辑/发布歌曲时会把 VIP 专属标记冲成 false。
--   * 本次给 music_song 增加 vip_only，并把它纳入 CatalogIndexService 的同步范围。
--
-- 存量数据：
--   * 本脚本只加列（默认 0）。已存在的 4 首 VIP 专属歌曲由 music-service 启动时的
--     CatalogDbBootstrap 按 catalog.json 里的 vipOnly=true 自动回填（幂等，只补 0 → 1）。
--
-- 执行方式：mysql -uroot -p fantasy_music < database/migrations/20261104-svc02-vip-only.sql
-- 可重复执行（用 information_schema 判断列是否存在）。
-- ============================================================

DROP PROCEDURE IF EXISTS `fantasy_add_song_vip_only`;

DELIMITER $$

CREATE PROCEDURE `fantasy_add_song_vip_only`()
BEGIN
    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = DATABASE()
                    AND TABLE_NAME = 'music_song'
                    AND COLUMN_NAME = 'vip_only') THEN
        ALTER TABLE `music_song`
            ADD COLUMN `vip_only` TINYINT(1) NOT NULL DEFAULT 0
                COMMENT 'VIP 专属（发布后写入 Redis 的 SongVO.vipOnly）' AFTER `favorite_count`;
    END IF;
END$$

DELIMITER ;

CALL `fantasy_add_song_vip_only`();
DROP PROCEDURE IF EXISTS `fantasy_add_song_vip_only`;
