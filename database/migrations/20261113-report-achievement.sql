-- SRS REC-03 听歌报告 / REC-04 查看听歌成就
--
-- 周报：按 t_play_history 最近 7 天实时聚合（不落报表，避免数据漂移）。
-- 成就：t_achievement 定义口径与门槛（服务首次访问自动补齐 7 条种子），
--       达标时自动写入 t_user_achievement（user + achievement 唯一）。
--
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS）；新库由 fantasy-library-service
-- 启动时的 db/schema.sql 自动建。

USE `fantasy_music`;

CREATE TABLE IF NOT EXISTS `t_achievement`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `code`        VARCHAR(40)     NOT NULL COMMENT '唯一编码',
    `name`        VARCHAR(40)     NOT NULL COMMENT '成就名称',
    `description` VARCHAR(120)             DEFAULT NULL COMMENT '说明',
    `icon`        VARCHAR(30)              DEFAULT NULL COMMENT '前端图标名',
    `metric`      VARCHAR(30)     NOT NULL COMMENT '统计口径：PLAY_COUNT/LISTEN_MINUTES/FAVORITE_COUNT/COMMENT_COUNT/GENRE_COUNT/ARTIST_COUNT',
    `threshold`   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '解锁门槛',
    `sort_no`     INT             NOT NULL DEFAULT 0 COMMENT '排序',
    `enabled`     TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '是否启用',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_code` (`code`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='成就定义';

CREATE TABLE IF NOT EXISTS `t_user_achievement`
(
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`        BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `achievement_id` BIGINT UNSIGNED NOT NULL COMMENT '成就ID',
    `unlocked_at`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '解锁时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_achievement` (`user_id`, `achievement_id`),
    KEY `idx_user_time` (`user_id`, `unlocked_at`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户成就解锁记录';

-- 成就定义种子（7 条，服务首次访问也会自动补齐，这里保证新库部署即有数据）
INSERT IGNORE INTO `t_achievement` (`code`, `name`, `description`, `icon`, `metric`, `threshold`, `sort_no`, `enabled`) VALUES
    ('FIRST_PLAY',  '初来乍到',   '完成第一次播放',   'play',       'PLAY_COUNT',      1,    1, 1),
    ('PLAY_100',    '音乐常客',   '累计播放 100 次',  'headphones', 'PLAY_COUNT',      100,  2, 1),
    ('MINUTES_600', '深夜听众',   '累计收听 600 分钟', 'clock',     'LISTEN_MINUTES',  600,  3, 1),
    ('GENRE_5',     '百变口味',   '听过 5 种曲风',    'disc',       'GENRE_COUNT',     5,    4, 1),
    ('ARTIST_10',   '歌手追随者', '听过 10 位歌手',   'star',       'ARTIST_COUNT',    10,   5, 1),
    ('FAVORITE_20', '收藏家',     '收藏 20 首歌曲',   'heart',      'FAVORITE_COUNT',  20,   6, 1),
    ('COMMENT_10',  '短评手',     '发表 10 条乐评',   'message',    'COMMENT_COUNT',   10,   7, 1);