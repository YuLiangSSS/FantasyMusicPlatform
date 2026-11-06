-- SRS ADM-05 广告发布 / VIP-05 看广告免费听
--
-- 规则（BR-13）：
--   * 广告由后台投放（启用/停用），播放页随机取一条启用广告；
--   * 观看 ≥15 秒才解锁，解锁只对当前歌曲有效、有效期 1 小时；
--   * 同一用户同一首歌每天最多解锁 3 次（由 t_ad_view_record 按天统计）。
--
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS）；新库由 fantasy-music-service
-- 启动时的 db/schema.sql 自动建。

USE `fantasy_music`;

CREATE TABLE IF NOT EXISTS `t_ad_material`
(
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `title`            VARCHAR(80)     NOT NULL COMMENT '广告标题',
    `advertiser`       VARCHAR(80)              DEFAULT NULL COMMENT '广告主',
    `cover_url`        VARCHAR(255)             DEFAULT NULL COMMENT '素材图',
    `link_url`         VARCHAR(255)             DEFAULT NULL COMMENT '点击跳转地址',
    `duration_seconds` INT             NOT NULL DEFAULT 15 COMMENT '观看时长（秒，最少 15）',
    `status`           VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    `weight`           INT             NOT NULL DEFAULT 1 COMMENT '权重（越大越容易被选中）',
    `create_by`        BIGINT UNSIGNED          DEFAULT NULL COMMENT '创建人',
    `create_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='广告素材';

CREATE TABLE IF NOT EXISTS `t_ad_view_record`
(
    `id`                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`             BIGINT UNSIGNED NOT NULL COMMENT '观看用户',
    `song_id`             BIGINT UNSIGNED NOT NULL COMMENT '解锁的歌曲',
    `ad_id`               BIGINT UNSIGNED          DEFAULT NULL COMMENT '广告ID',
    `watched_seconds`     INT             NOT NULL DEFAULT 0 COMMENT '实际观看秒数',
    `unlock_expire_time`  DATETIME        NOT NULL COMMENT '解锁过期时间（1 小时）',
    `create_time`         DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_song_time` (`user_id`, `song_id`, `create_time`),
    KEY `idx_expire` (`unlock_expire_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='广告观看与单曲解锁记录';
