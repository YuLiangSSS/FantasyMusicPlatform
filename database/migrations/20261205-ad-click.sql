-- SRS ADM-05：广告点击统计（CTR）
CREATE TABLE IF NOT EXISTS `t_ad_click_record`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `ad_id`       BIGINT UNSIGNED NOT NULL COMMENT '广告ID',
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '点击用户ID',
    `song_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '点击时所在歌曲ID',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_ad_time` (`ad_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='广告点击记录';
