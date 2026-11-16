-- 广告视频与播放统计（SRS ADM-05 / VIP-05）
-- 1) 广告素材增加视频地址（后台本地上传，前台播放页播放）；
-- 2) 新增广告播放记录：观看满 15 秒才算一次有效播放（counted=1），未满只记一次尝试。
ALTER TABLE `t_ad_material`
    ADD COLUMN `video_url` VARCHAR(500) DEFAULT NULL COMMENT '广告视频地址（后台本地上传）' AFTER `cover_url`;

CREATE TABLE IF NOT EXISTS `t_ad_play_record`
(
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `ad_id`           BIGINT UNSIGNED NOT NULL COMMENT '广告ID',
    `user_id`         BIGINT UNSIGNED NOT NULL COMMENT '观看用户ID',
    `song_id`         BIGINT UNSIGNED          DEFAULT NULL COMMENT '观看时所在歌曲ID',
    `watched_seconds` INT             NOT NULL DEFAULT 0 COMMENT '本次实际观看秒数',
    `counted`         TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否计入有效播放（观看满 15 秒=1）',
    `create_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_ad_time` (`ad_id`, `create_time`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='广告播放记录（满15秒才计一次有效播放）';
