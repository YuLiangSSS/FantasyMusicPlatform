-- 歌手关注关系（用户关注音乐人）
-- 详情页「关注」按钮：关注后 cre_singer_info.follower_count +1，并同步 Redis 的歌手详情缓存。
-- 幂等：CREATE TABLE IF NOT EXISTS，可重复执行。
CREATE TABLE IF NOT EXISTS `cre_singer_follow`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '关注人（t_user.id）',
    `singer_id`   BIGINT UNSIGNED NOT NULL COMMENT '被关注歌手（cre_singer_info.id）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_singer` (`user_id`, `singer_id`),
    KEY `idx_singer_time` (`singer_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌手关注关系';
