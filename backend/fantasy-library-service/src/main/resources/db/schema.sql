-- 幻乐 Fantasy Music：收藏 / 歌单 / 播放记录（MySQL）
CREATE TABLE IF NOT EXISTS `t_favorite`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `source_scene` VARCHAR(20)    NOT NULL DEFAULT 'SEARCH' COMMENT '收藏来源场景：SEARCH/RECOMMEND/PLAYLIST/PLAYER/OTHER',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_song` (`user_id`, `song_id`),
    KEY `idx_song` (`song_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='收藏表';

CREATE TABLE IF NOT EXISTS `t_playlist`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '创建者ID',
    `name`        VARCHAR(30)     NOT NULL COMMENT '歌单名',
    `description` VARCHAR(200)             DEFAULT NULL COMMENT '简介',
    `tags`        VARCHAR(200)             DEFAULT NULL COMMENT '标签，逗号分隔，最多 3 个',
    `cover_url`   VARCHAR(255)             DEFAULT NULL COMMENT '封面',
    `is_public`   TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '是否公开',
    `play_count`  BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '播放次数',
    `song_count`  INT             NOT NULL DEFAULT 0 COMMENT '歌曲数',
    `favorite_count` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '收藏数（冗余计数，明细见 pl_playlist_favorite）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_name` (`user_id`, `name`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌单表';

CREATE TABLE IF NOT EXISTS `t_playlist_song`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `playlist_id` BIGINT UNSIGNED NOT NULL COMMENT '歌单ID',
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `sort_order`  INT             NOT NULL DEFAULT 0 COMMENT '排序',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_playlist_song` (`playlist_id`, `song_id`),
    KEY `idx_song` (`song_id`),
    CONSTRAINT `fk_playlist_song_playlist` FOREIGN KEY (`playlist_id`) REFERENCES `t_playlist` (`id`) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌单歌曲关联表';

CREATE TABLE IF NOT EXISTS `t_play_history`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`       BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `action_type`   VARCHAR(20)     NOT NULL DEFAULT 'PLAY' COMMENT 'PLAY/FAVORITE/LIKE',
    `is_completed`  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否听完',
    `play_duration` INT             NOT NULL DEFAULT 0 COMMENT '实际播放时长(秒)',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_song` (`user_id`, `song_id`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='播放行为记录表';

CREATE TABLE IF NOT EXISTS `t_play_progress`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`      BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `position_sec` INT             NOT NULL DEFAULT 0 COMMENT '已播放位置(秒)',
    `duration_sec` INT                      DEFAULT NULL COMMENT '歌曲总时长(秒)',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_song` (`user_id`, `song_id`),
    KEY `idx_user_time` (`user_id`, `update_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='播放进度持久化表';

CREATE TABLE IF NOT EXISTS `t_play_download_record`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `expire_time` DATETIME        NULL COMMENT '离线有效期截止时间(VIP 30天/普通7天；已购单曲 NULL=永久)',
    `quality`     VARCHAR(16)     NOT NULL DEFAULT 'STANDARD' COMMENT '音质档位：STANDARD/HQ/LOSSLESS',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_song` (`user_id`, `song_id`),
    KEY `idx_expire` (`expire_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌曲下载记录表';

CREATE TABLE IF NOT EXISTS `t_user_dislike`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `artist_id`   BIGINT UNSIGNED          DEFAULT NULL COMMENT '歌手ID（提交时快照，用于歌手降权）',
    `scope`       VARCHAR(16)     NOT NULL DEFAULT 'SONG' COMMENT '屏蔽作用域：SONG单曲/ARTIST歌手',
    `expire_time` DATETIME                 DEFAULT NULL COMMENT '失效时间（NULL=永久屏蔽）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_song` (`user_id`, `song_id`),
    KEY `idx_user_artist_time` (`user_id`, `artist_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户负反馈（不感兴趣）表';

-- ----------------------------------------------------------------------------
-- 歌曲论坛（评论区）：t_comment 评论/回复、t_comment_like 点赞
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `t_comment`
(
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `song_id`          BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `user_id`          BIGINT UNSIGNED NOT NULL COMMENT '评论用户ID',
    `root_id`          BIGINT UNSIGNED          DEFAULT NULL COMMENT '根评论ID，null 表示根评论',
    `reply_to_user_id` BIGINT UNSIGNED          DEFAULT NULL COMMENT '回复目标用户',
    `content`          VARCHAR(500)    NOT NULL COMMENT '评论内容（1-500 字）',
    `like_count`       INT             NOT NULL DEFAULT 0 COMMENT '点赞数',
    `create_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_song_root_time` (`song_id`, `root_id`, `create_time`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌曲评论/论坛';

CREATE TABLE IF NOT EXISTS `t_comment_like`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `comment_id`  BIGINT UNSIGNED NOT NULL COMMENT '评论ID',
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '点赞用户ID',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_comment_user` (`comment_id`, `user_id`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='评论点赞';

CREATE TABLE IF NOT EXISTS `t_notification`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `receiver_id`   BIGINT UNSIGNED NOT NULL COMMENT '接收人ID',
    `sender_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '发送人ID（系统公告为 NULL）',
    `receiver_role` VARCHAR(20)     NOT NULL DEFAULT 'USER' COMMENT '接收者角色 USER/ADMIN（预留管理员待办通知）',
    `type`          VARCHAR(32)     NOT NULL COMMENT '消息类型 reply/like/system/admin_appeal/admin_report',
    `category`      VARCHAR(20)     NOT NULL DEFAULT 'interact' COMMENT '分类 interact=互动 system=系统通知',
    `title`         VARCHAR(100)             DEFAULT NULL COMMENT '消息标题（公告标题等）',
    `content`       VARCHAR(500)             DEFAULT NULL COMMENT '消息内容（被回复/被点赞的评论原文快照）',
    `biz_id`        BIGINT UNSIGNED          DEFAULT NULL COMMENT '关联业务ID（评论ID等）',
    `notice_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '关联公告ID（t_notice.id，公告撤回）',
    `song_id`       BIGINT UNSIGNED          DEFAULT NULL COMMENT '关联歌曲ID（用于跳转歌曲页面）',
    `is_read`       TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已读',
    `is_deleted`    TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已删除（逻辑删除）',
    `is_recalled`   TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已撤回',
    `recall_time`   DATETIME                 DEFAULT NULL COMMENT '撤回时间',
    `expire_time`   DATETIME                 DEFAULT NULL COMMENT '过期时间（公告有效期，NULL 表示永不过期）',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_receiver_cat_time` (`receiver_id`, `category`, `create_time`),
    KEY `idx_receiver_read` (`receiver_id`, `is_read`),
    KEY `idx_type_biz` (`type`, `biz_id`),
    KEY `idx_notice` (`notice_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='站内消息通知';

-- SRS ADM-04：平台公告 / 信息推送（草稿、定向群体、发布）
CREATE TABLE IF NOT EXISTS `t_notice`
(
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `title`           VARCHAR(64)     NOT NULL COMMENT '公告标题',
    `content`         VARCHAR(2000)   NOT NULL COMMENT '公告内容',
    `notice_type`     VARCHAR(16)     NOT NULL DEFAULT 'system' COMMENT 'system/activity/audit/vip/interact',
    `target_group`    VARCHAR(16)     NOT NULL DEFAULT 'ALL' COMMENT 'ALL/USER/CREATOR/SPECIFIED',
    `target_user_ids` VARCHAR(4000)            DEFAULT NULL COMMENT '指定用户ID，逗号分隔（最多 500 人）',
    `status`          VARCHAR(16)     NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED',
    `expire_days`     INT             NOT NULL DEFAULT 0 COMMENT '有效期天数，0=长期',
    `publisher_id`    BIGINT UNSIGNED          DEFAULT NULL COMMENT '发布管理员',
    `publish_time`    DATETIME                 DEFAULT NULL COMMENT '发布时间',
    `delivered`       INT             NOT NULL DEFAULT 0 COMMENT '实际送达人数',
    `create_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status_time` (`status`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='平台公告/信息推送';

-- SVC-04：歌单收藏关系（新增，表名对齐需求规格 pl_playlist_favorite）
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
-- SVC-08：内容举报工单（SRS SOC-05 提交举报 / ADM-06 举报处理）
CREATE TABLE IF NOT EXISTS `t_report`
(
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `reporter_id`    BIGINT UNSIGNED NOT NULL COMMENT '举报人ID',
    `reporter_name`  VARCHAR(64)              DEFAULT NULL COMMENT '举报人用户名快照',
    `target_type`    VARCHAR(16)     NOT NULL COMMENT '被举报对象类型：SONG/COMMENT/USER',
    `target_id`      BIGINT UNSIGNED NOT NULL COMMENT '被举报对象ID',
    `target_title`   VARCHAR(200)             DEFAULT NULL COMMENT '被举报对象标题快照',
    `target_user_id` BIGINT UNSIGNED          DEFAULT NULL COMMENT '被举报对象作者ID',
    `reason`         VARCHAR(24)     NOT NULL COMMENT '举报原因：INFRINGE/PORN/ABUSE/SPAM/ILLEGAL/OTHER',
    `detail`         VARCHAR(500)             DEFAULT NULL COMMENT '补充说明',
    `evidence_urls`  VARCHAR(1000)            DEFAULT NULL COMMENT '举证材料图片地址，逗号分隔（最多 3 张）',
    `status`         VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING待处理/VERIFYING核实中/ACCEPTED已受理/REJECTED已驳回/MERGED已合并',
    `handler_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '处理人ID',
    `handle_note`    VARCHAR(500)             DEFAULT NULL COMMENT '处理备注',
    `handle_time`    DATETIME                 DEFAULT NULL COMMENT '处理时间',
    `merge_into_id`  BIGINT UNSIGNED          DEFAULT NULL COMMENT '并入的主工单ID（合并处理）',
    `create_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status_id` (`status`, `id`),
    KEY `idx_reporter_time` (`reporter_id`, `create_time`),
    KEY `idx_target` (`target_type`, `target_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='内容举报工单';

-- 成就定义（SRS REC-04 查看听歌成就）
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

-- 用户已解锁成就（SRS REC-04）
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

-- 敏感词库（SRS BR-08：评论/私信/动态/昵称简介过滤）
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

-- 敏感词命中留痕（供后台复核）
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
-- SVC-10：用户偏好 / 推荐效果回写 / 周报快照（与 migrations/20261117-recommend-insight.sql 一致）
CREATE TABLE IF NOT EXISTS `rec_user_preference`
(
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`        BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `top_genre`      VARCHAR(40)              DEFAULT NULL COMMENT '权重最高的曲风',
    `genre_json`     TEXT COMMENT '曲风权重 JSON',
    `play_count`     INT             NOT NULL DEFAULT 0 COMMENT '窗口内播放次数',
    `favorite_count` INT             NOT NULL DEFAULT 0 COMMENT '窗口内收藏数',
    `window_days`    SMALLINT        NOT NULL DEFAULT 30 COMMENT '统计窗口天数',
    `create_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user` (`user_id`),
    KEY `idx_top_genre` (`top_genre`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='用户偏好（SVC-10）';

CREATE TABLE IF NOT EXISTS `rec_recommend_record`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '被推荐的歌曲ID',
    `scene`       VARCHAR(20)     NOT NULL DEFAULT 'GUESS' COMMENT 'GUESS/PLAYLIST/HOME',
    `batch_id`    VARCHAR(40)              DEFAULT NULL COMMENT '曝光批次',
    `position`    INT             NOT NULL DEFAULT 0 COMMENT '批次内位置',
    `clicked`     TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否点击/播放',
    `played`      TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否真的播放',
    `click_time`  DATETIME                 DEFAULT NULL COMMENT '点击时间',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '曝光时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `create_time`),
    KEY `idx_song_time` (`song_id`, `create_time`),
    KEY `idx_batch` (`batch_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='推荐曝光/点击记录（SVC-10）';

CREATE TABLE IF NOT EXISTS `rec_listen_report`
(
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`         BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `week_start`      DATE            NOT NULL COMMENT '区间开始日',
    `week_end`        DATE            NOT NULL COMMENT '区间结束日',
    `play_count`      INT             NOT NULL DEFAULT 0 COMMENT '播放次数',
    `completed_count` INT             NOT NULL DEFAULT 0 COMMENT '完整听完次数',
    `total_seconds`   BIGINT          NOT NULL DEFAULT 0 COMMENT '总时长（秒）',
    `unique_songs`    INT             NOT NULL DEFAULT 0 COMMENT '不同歌曲数',
    `unique_artists`  INT             NOT NULL DEFAULT 0 COMMENT '不同歌手数',
    `top_song_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '播放最多歌曲',
    `top_artist_id`   BIGINT UNSIGNED          DEFAULT NULL COMMENT '播放最多歌手',
    `top_genre`       VARCHAR(40)              DEFAULT NULL COMMENT '最常听曲风',
    `summary_json`    TEXT COMMENT '完整周报快照',
    `create_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_week` (`user_id`, `week_start`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='周听歌报告快照（SVC-10）';