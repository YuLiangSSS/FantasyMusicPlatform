-- ============================================================
-- SVC-02 曲库内容服务：新增曲库后台维护表
--
-- 新增：
--   cre_singer_info   歌手扩展资料
--   music_category    曲风分类（父子层级）
--   music_album       专辑
--   music_song        歌曲（含 review_status 审核状态 / publish_status 发布状态）
--   music_lyric       歌词（与歌曲 1:1）
--   music_song_tag    歌曲标签（多值）
--   music_song_audit  审核/发布操作记录（需求里挂在 admin-service 的审核记录）
--
-- 说明：
--   * 对外读取仍走 Redis；这些表是后台维护的事实来源，发布/下架时由 music-service 同步 Redis。
--   * 脚本可重复执行（全部 CREATE TABLE IF NOT EXISTS）。
--   * music-service 首次启动且 music_song 为空时，会把 data/catalog.json 的 69 首演示曲库导入这些表
--     （状态置为 APPROVED + PUBLISHED，与 Redis 现有读模型一致）。
--   * 执行方式：mysql -uroot -p fantasy_music < database/migrations/20261102-svc02-catalog.sql
-- ============================================================
-- ============================================================
-- SVC-02 曲库内容服务：曲库后台维护数据（MySQL）
--
-- 说明：
--   * 现有对外读取路径仍然走 Redis（Redis 是「已发布曲库」的读模型），
--     这些表是后台维护用的事实来源；发布/下架时由 CatalogIndexService 同步 Redis。
--   * 表名沿用需求规格：music_song / music_album / music_category / music_lyric /
--     music_song_tag / cre_singer_info；审核记录用 music_song_audit。
--   * 全部 CREATE TABLE IF NOT EXISTS，随服务启动执行，幂等。
-- ============================================================

-- 歌手扩展资料
CREATE TABLE IF NOT EXISTS `cre_singer_info`
(
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `name`           VARCHAR(80)     NOT NULL COMMENT '歌手名',
    `avatar_url`     VARCHAR(255)             DEFAULT NULL COMMENT '头像',
    `cover_url`      VARCHAR(255)             DEFAULT NULL COMMENT '主页封面',
    `bio`            VARCHAR(1000)            DEFAULT NULL COMMENT '简介（扩展资料）',
    `genre`          VARCHAR(40)              DEFAULT NULL COMMENT '主要曲风',
    `region`         VARCHAR(40)              DEFAULT NULL COMMENT '地区',
    `follower_count` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '关注数',
    `song_count`     INT             NOT NULL DEFAULT 0 COMMENT '作品数',
    `album_count`    INT             NOT NULL DEFAULT 0 COMMENT '专辑数',
    `pinyin`         VARCHAR(120)             DEFAULT NULL COMMENT '全拼（检索用）',
    `initials`       VARCHAR(40)              DEFAULT NULL COMMENT '首字母（检索用）',
    `status`         VARCHAR(20)     NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    `create_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_name` (`name`),
    KEY `idx_genre` (`genre`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌手扩展资料';

-- 曲风分类（支持父子层级）
CREATE TABLE IF NOT EXISTS `music_category`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `name`        VARCHAR(40)     NOT NULL COMMENT '分类名（如 流行/说唱/国风）',
    `parent_id`   BIGINT UNSIGNED          DEFAULT NULL COMMENT '父分类，NULL 表示一级',
    `level`       TINYINT         NOT NULL DEFAULT 1 COMMENT '层级：1/2/3',
    `sort_no`     INT             NOT NULL DEFAULT 0 COMMENT '排序',
    `status`      VARCHAR(20)     NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_parent_name` (`parent_id`, `name`),
    KEY `idx_parent` (`parent_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='曲风分类';

-- 专辑
CREATE TABLE IF NOT EXISTS `music_album`
(
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `name`           VARCHAR(120)    NOT NULL COMMENT '专辑名',
    `artist_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '歌手ID（cre_singer_info.id）',
    `cover_url`      VARCHAR(255)             DEFAULT NULL COMMENT '封面',
    `release_date`   DATE                     DEFAULT NULL COMMENT '发行日期',
    `description`    VARCHAR(500)             DEFAULT NULL COMMENT '简介',
    `publish_status` VARCHAR(20)     NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/UNPUBLISHED',
    `create_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_artist` (`artist_id`),
    KEY `idx_status` (`publish_status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='专辑';

-- 歌曲（含审核状态与发布状态）
CREATE TABLE IF NOT EXISTS `music_song`
(
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `title`          VARCHAR(120)    NOT NULL COMMENT '歌名',
    `subtitle`       VARCHAR(120)             DEFAULT NULL COMMENT '副标题',
    `artist_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '歌手ID',
    `artist_name`    VARCHAR(80)              DEFAULT NULL COMMENT '歌手名（冗余，便于检索）',
    `album_id`       BIGINT UNSIGNED          DEFAULT NULL COMMENT '专辑ID',
    `album_name`     VARCHAR(120)             DEFAULT NULL COMMENT '专辑名（冗余）',
    `category_id`    BIGINT UNSIGNED          DEFAULT NULL COMMENT '曲风分类ID（music_category.id）',
    `genre`          VARCHAR(40)              DEFAULT NULL COMMENT '曲风名（与 Redis 索引一致）',
    `cover_url`      VARCHAR(255)             DEFAULT NULL COMMENT '封面',
    `audio_url`      VARCHAR(255)             DEFAULT NULL COMMENT '音频地址',
    `duration`       INT             NOT NULL DEFAULT 0 COMMENT '时长（秒）',
    `release_date`   DATE                     DEFAULT NULL COMMENT '发行日期',
    `play_count`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '播放量',
    `favorite_count` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '收藏数',
    `track_no`       INT             NOT NULL DEFAULT 1 COMMENT '专辑内序号',
    `pinyin`         VARCHAR(160)             DEFAULT NULL COMMENT '歌名全拼（检索）',
    `initials`       VARCHAR(60)              DEFAULT NULL COMMENT '歌名首字母（检索）',
    `has_lyric`      TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '是否有歌词',
    `review_status`  VARCHAR(20)     NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING/APPROVED/REJECTED',
    `publish_status` VARCHAR(20)     NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/UNPUBLISHED',
    `audit_remark`   VARCHAR(255)             DEFAULT NULL COMMENT '最近一次审核意见',
    `create_by`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '创建人',
    `update_by`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '最后修改人',
    `create_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status` (`review_status`, `publish_status`),
    KEY `idx_artist` (`artist_id`),
    KEY `idx_album` (`album_id`),
    KEY `idx_category` (`category_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌曲（含审核/发布状态）';

-- 歌词（与歌曲 1:1）
CREATE TABLE IF NOT EXISTS `music_lyric`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `content`     MEDIUMTEXT COMMENT 'LRC 文本',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_song` (`song_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌词';

-- 歌曲标签（多值）
CREATE TABLE IF NOT EXISTS `music_song_tag`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `tag_name`    VARCHAR(30)     NOT NULL COMMENT '标签名',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_song_tag` (`song_id`, `tag_name`),
    KEY `idx_tag` (`tag_name`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌曲标签';

-- 审核 / 发布操作记录（对应需求里的 admin-service 审核记录）
CREATE TABLE IF NOT EXISTS `music_song_audit`
(
    `id`                 BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `song_id`            BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `action`             VARCHAR(20)     NOT NULL COMMENT 'SUBMIT/APPROVE/REJECT/PUBLISH/UNPUBLISH',
    `from_review_status` VARCHAR(20)              DEFAULT NULL,
    `to_review_status`   VARCHAR(20)              DEFAULT NULL,
    `from_publish_status` VARCHAR(20)             DEFAULT NULL,
    `to_publish_status`  VARCHAR(20)              DEFAULT NULL,
    `operator_id`        BIGINT UNSIGNED          DEFAULT NULL COMMENT '操作人',
    `operator_name`      VARCHAR(80)              DEFAULT NULL COMMENT '操作人用户名',
    `remark`             VARCHAR(255)             DEFAULT NULL COMMENT '备注/驳回理由',
    `create_time`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_song_time` (`song_id`, `create_time`),
    KEY `idx_action` (`action`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='曲库审核/发布记录';
