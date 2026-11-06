-- SRS BR-08 敏感词过滤 + BR-15 播放量防刷
--
-- 敏感词：
--   * ``t_sensitive_word`` 词库（后台可增删，进程内缓存 60 秒）；
--   * ``t_sensitive_hit`` 命中留痕（用户 / 场景 / 命中词 / 内容片段），供后台复核；
--   * 评论、私信、动态、昵称/简介写入前统一过滤，命中即拒绝。
-- 播放防刷：
--   * 同用户同歌 5 分钟内重复上报只计一次（Redis 去重键，见 RedisKeys.playDedup）；
--   * 单用户每分钟上报超阈值记入风控集合（RedisKeys.RISK_USERS）。
--
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS + INSERT IGNORE）。

USE `fantasy_music`;

CREATE TABLE IF NOT EXISTS `t_sensitive_word`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `word`        VARCHAR(40)     NOT NULL COMMENT '敏感词',
    `enabled`     TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '是否启用',
    `create_by`   BIGINT UNSIGNED          DEFAULT NULL COMMENT '创建人（管理员）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_word` (`word`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='敏感词库';

CREATE TABLE IF NOT EXISTS `t_sensitive_hit`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '触发用户',
    `scene`       VARCHAR(20)     NOT NULL COMMENT '场景：COMMENT/MOMENT/PROFILE/MESSAGE',
    `hit_word`    VARCHAR(40)     NOT NULL COMMENT '命中的词',
    `excerpt`     VARCHAR(120)             DEFAULT NULL COMMENT '内容片段（截断）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `create_time`),
    KEY `idx_scene_time` (`scene`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='敏感词命中记录';

-- 初始词库（通用违规示例，后台可继续增删）
INSERT IGNORE INTO `t_sensitive_word` (`word`, `enabled`) VALUES
    ('赌博', 1),
    ('诈骗', 1),
    ('代开发票', 1);
