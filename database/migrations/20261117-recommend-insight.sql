-- ============================================================
-- SVC-10 推荐与听歌报告：补齐 3 张缺失表
--
-- 补齐内容：
--   rec_user_preference   用户偏好（近 N 天曲风权重，供推荐召回与报告复用）
--   rec_recommend_record 推荐曝光/点击记录（推荐效果回写与 CTR 统计）
--   rec_listen_report     周听歌报告快照（支持查看往期，不再每次实时算）
--
-- 说明：
--   * 成就相关的 rec_achievement / rec_user_achievement 已由
--     t_achievement / t_user_achievement 实现，本次不重复建表。
--   * 全部 CREATE TABLE IF NOT EXISTS，可重复执行。
--   * 执行方式（推荐）：scripts\apply-migrations.ps1
-- ============================================================

CREATE TABLE IF NOT EXISTS `rec_user_preference`
(
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`        BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `top_genre`      VARCHAR(40)              DEFAULT NULL COMMENT '权重最高的曲风',
    `genre_json`     TEXT COMMENT '曲风权重 JSON：{"电子":12,"流行":7}',
    `play_count`     INT             NOT NULL DEFAULT 0 COMMENT '窗口内播放次数',
    `favorite_count` INT             NOT NULL DEFAULT 0 COMMENT '窗口内收藏数',
    `window_days`    SMALLINT        NOT NULL DEFAULT 30 COMMENT '统计窗口天数',
    `create_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user` (`user_id`),
    KEY `idx_top_genre` (`top_genre`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户偏好（SVC-10）';

CREATE TABLE IF NOT EXISTS `rec_recommend_record`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '被推荐的歌曲ID',
    `scene`       VARCHAR(20)     NOT NULL DEFAULT 'GUESS' COMMENT '场景：GUESS/PLAYLIST/HOME',
    `batch_id`    VARCHAR(40)              DEFAULT NULL COMMENT '一次曝光批次的标识',
    `position`    INT             NOT NULL DEFAULT 0 COMMENT '在批次里的位置（0 开始）',
    `clicked`     TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否被点击/播放',
    `played`      TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否真的播放',
    `click_time`  DATETIME                 DEFAULT NULL COMMENT '点击时间',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '曝光时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `create_time`),
    KEY `idx_song_time` (`song_id`, `create_time`),
    KEY `idx_batch` (`batch_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='推荐曝光/点击记录（SVC-10 效果回写）';

CREATE TABLE IF NOT EXISTS `rec_listen_report`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `week_start`    DATE            NOT NULL COMMENT '统计区间开始日',
    `week_end`      DATE            NOT NULL COMMENT '统计区间结束日',
    `play_count`    INT             NOT NULL DEFAULT 0 COMMENT '播放次数',
    `completed_count` INT           NOT NULL DEFAULT 0 COMMENT '完整听完次数',
    `total_seconds` BIGINT          NOT NULL DEFAULT 0 COMMENT '总收听时长（秒）',
    `unique_songs`  INT             NOT NULL DEFAULT 0 COMMENT '不同歌曲数',
    `unique_artists` INT            NOT NULL DEFAULT 0 COMMENT '不同歌手数',
    `top_song_id`   BIGINT UNSIGNED          DEFAULT NULL COMMENT '播放最多歌曲',
    `top_artist_id` BIGINT UNSIGNED          DEFAULT NULL COMMENT '播放最多歌手',
    `top_genre`     VARCHAR(40)              DEFAULT NULL COMMENT '最常听曲风',
    `summary_json`  TEXT COMMENT '完整周报快照（含 TopN 与每日分布）',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_week` (`user_id`, `week_start`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='周听歌报告快照（SVC-10）';
