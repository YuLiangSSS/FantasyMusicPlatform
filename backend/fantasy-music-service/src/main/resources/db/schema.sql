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
    `user_id`        BIGINT UNSIGNED          DEFAULT NULL COMMENT '关联的用户ID（歌手即用户，可为空表示纯曲库歌手）',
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
    UNIQUE KEY `uk_user_id` (`user_id`),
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
    `language`       VARCHAR(20)              DEFAULT NULL COMMENT '语种（SRS CRE-02）',
    `cover_url`      VARCHAR(255)             DEFAULT NULL COMMENT '封面',
    `audio_url`      VARCHAR(255)             DEFAULT NULL COMMENT '音频地址',
    `duration`       INT             NOT NULL DEFAULT 0 COMMENT '时长（秒）',
    `release_date`   DATE                     DEFAULT NULL COMMENT '发行日期',
    `play_count`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '播放量',
    `favorite_count` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '收藏数',
    `vip_only`       TINYINT(1)      NOT NULL DEFAULT 0 COMMENT 'VIP 专属（兼容字段，等价 song_level ∈ 1,2）',
    `song_level`     TINYINT         NOT NULL DEFAULT 0 COMMENT '曲目级别：0 免费/1 会员/2 超级会员/3 收费单曲（SRS song_level）',
    `price_coin`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '收费单曲价格（星币，song_level=3 时有效）',
    `free_trial_seconds` INT         NOT NULL DEFAULT 30 COMMENT '每首歌试听时长（秒，默认 30）',
    `track_no`       INT             NOT NULL DEFAULT 1 COMMENT '专辑内序号',
    `pinyin`         VARCHAR(160)             DEFAULT NULL COMMENT '歌名全拼（检索）',
    `initials`       VARCHAR(60)              DEFAULT NULL COMMENT '歌名首字母（检索）',
    `has_lyric`      TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '是否有歌词',
    `review_status`  VARCHAR(20)     NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING/APPROVED/REJECTED',
    `publish_status` VARCHAR(20)     NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/UNPUBLISHED',
    `freeze_status`  TINYINT         NOT NULL DEFAULT 0 COMMENT '冻结状态：0 正常/1 已冻结',
    `freeze_reason`  VARCHAR(200)             DEFAULT NULL COMMENT '冻结原因',
    `freeze_time`    DATETIME                 DEFAULT NULL COMMENT '冻结时间',
    `freeze_by`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '冻结操作人',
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

-- 收费单曲购买记录（SRS VIP-03「购买收费歌曲」）
CREATE TABLE IF NOT EXISTS `t_song_purchase`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '购买人ID',
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `price_coin`  BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '成交价格（星币）',
    `trade_no`    VARCHAR(40)              DEFAULT NULL COMMENT '钱包流水号（t_wallet_tx.biz_no）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_song` (`user_id`, `song_id`),
    KEY `idx_song` (`song_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='收费单曲购买记录';

-- 打赏礼物目录（SRS SET-01）
CREATE TABLE IF NOT EXISTS `t_gift`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `name`        VARCHAR(64)     NOT NULL COMMENT '礼物名称',
    `icon`        VARCHAR(32)              DEFAULT NULL COMMENT '礼物图标（emoji 或图片地址）',
    `price_coin`  BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '单价（星币）',
    `description` VARCHAR(200)             DEFAULT NULL COMMENT '礼物说明',
    `status`      VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    `sort_no`     INT             NOT NULL DEFAULT 0 COMMENT '排序号（越小越靠前）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status_sort` (`status`, `sort_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='打赏礼物目录';

INSERT INTO `t_gift` (`id`, `name`, `icon`, `price_coin`, `description`, `status`, `sort_no`)
VALUES (1, '星光', '🌟', 10, '一点点心意，点亮创作', 'ENABLED', 1),
       (2, '音符', '🎵', 50, '为旋律加一个音符', 'ENABLED', 2),
       (3, '麦克风', '🎤', 100, '把舞台交给 TA', 'ENABLED', 3),
       (4, '皇冠', '👑', 520, '加冕今日最佳', 'ENABLED', 4),
       (5, '火箭', '🚀', 1314, '送 TA 一首歌冲上云霄', 'ENABLED', 5)
ON DUPLICATE KEY UPDATE `name` = VALUES(`name`), `price_coin` = VALUES(`price_coin`), `icon` = VALUES(`icon`);

-- 打赏歌手（SRS SET-01）
CREATE TABLE IF NOT EXISTS `t_tip`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `from_user_id` BIGINT UNSIGNED NOT NULL COMMENT '打赏人ID',
    `from_user_name` VARCHAR(64)            DEFAULT NULL COMMENT '打赏人昵称快照（送礼播报展示）',
    `singer_id`    BIGINT UNSIGNED NOT NULL COMMENT '被打赏歌手ID（cre_singer_info.id）',
    `song_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '关联歌曲ID（可选）',
    `coins`        BIGINT UNSIGNED NOT NULL COMMENT '打赏星币数',
    `gift_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '礼物ID（SRS SET-01 礼物目录）',
    `gift_name`    VARCHAR(64)              DEFAULT NULL COMMENT '礼物名称快照',
    `quantity`     INT             NOT NULL DEFAULT 1 COMMENT '礼物数量 1~99',
    `remark`       VARCHAR(200)             DEFAULT NULL COMMENT '留言',
    `reply_content` VARCHAR(500)            DEFAULT NULL COMMENT '歌手/送礼人的感谢回复',
    `reply_by`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '回复人用户ID',
    `reply_by_name` VARCHAR(64)             DEFAULT NULL COMMENT '回复人昵称快照',
    `reply_time`   DATETIME                 DEFAULT NULL COMMENT '回复时间',
    `trade_no`     VARCHAR(40)              DEFAULT NULL COMMENT '钱包流水号（t_wallet_tx.biz_no）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_singer_time` (`singer_id`, `create_time`),
    KEY `idx_from_time` (`from_user_id`, `create_time`),
    KEY `idx_song` (`song_id`),
    KEY `idx_time` (`create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='打赏歌手记录';

-- 收益分成规则（SRS SET-03）：打赏 / 购曲 / 会员费 / 广告分成比例由后台配置
CREATE TABLE IF NOT EXISTS `t_share_rule`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `rule_type`    VARCHAR(16)     NOT NULL COMMENT '收入类型：TIP 打赏 / PURCHASE 购曲 / MEMBERSHIP 会员费 / AD 广告',
    `rule_name`    VARCHAR(32)     NOT NULL COMMENT '规则名称',
    `rate_percent` INT             NOT NULL DEFAULT 50 COMMENT '创作者分成比例（0~100，百分数）',
    `description`  VARCHAR(200)             DEFAULT NULL COMMENT '规则说明',
    `update_by`    BIGINT UNSIGNED          DEFAULT NULL COMMENT '最后修改人（管理员）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_rule_type` (`rule_type`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='收益分成规则';

INSERT INTO `t_share_rule` (`rule_type`, `rule_name`, `rate_percent`, `description`)
VALUES ('TIP', '打赏分成', 50, '观众打赏星币，歌手与平台各 50%'),
       ('PURCHASE', '购曲分成', 70, '付费单曲成交价，歌手 70%、平台 30%'),
       ('MEMBERSHIP', '会员费分成', 50, '会员费收入按当月会员收听占比平分给歌手，歌手合计 50%'),
       ('AD', '广告分成', 50, '广告观看收入按当月播放占比分给歌手，歌手合计 50%')
ON DUPLICATE KEY UPDATE `rule_name` = VALUES(`rule_name`), `description` = VALUES(`description`);

-- 歌手收益账单（SRS SET-03）：打赏 / 收费单曲分成入账，按月结算后可提现
CREATE TABLE IF NOT EXISTS `t_singer_income`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `singer_id`    BIGINT UNSIGNED NOT NULL COMMENT '收益归属歌手ID',
    `biz_type`     VARCHAR(16)     NOT NULL COMMENT '收入来源：TIP 打赏 / PURCHASE 购曲 / MEMBERSHIP 会员收听平分 / AD 广告分成',
    `biz_no`       VARCHAR(40)              DEFAULT NULL COMMENT '业务流水号（钱包流水号，幂等去重）',
    `coins`        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '收入星币数',
    `status`       VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待结算/SETTLED 已结算/WITHDRAWN 已提现',
    `bill_month`   VARCHAR(7)      NOT NULL COMMENT '账期 yyyy-MM',
    `settle_batch` VARCHAR(32)              DEFAULT NULL COMMENT '结算批次号',
    `settle_time`  DATETIME                 DEFAULT NULL COMMENT '结算时间',
    `remark`       VARCHAR(200)             DEFAULT NULL COMMENT '分成口径说明（如会员收听占比）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_singer_month` (`singer_id`, `bill_month`),
    KEY `idx_status_month` (`status`, `bill_month`),
    KEY `idx_biz_no` (`biz_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌手收益账单';

-- 收益提现申请（SRS SET-02）：三档 1000/5000/10000 星币，仅已结算收益可提
CREATE TABLE IF NOT EXISTS `t_withdraw_apply`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '申请人（歌手账号）',
    `singer_id`    BIGINT UNSIGNED NOT NULL COMMENT '收益归属歌手ID',
    `coins`        BIGINT UNSIGNED NOT NULL COMMENT '提现星币数（1000/5000/10000）',
    `amount_yuan`  BIGINT UNSIGNED NOT NULL COMMENT '折算人民币（元）',
    `status`       VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待打款/PAID 已打款/REJECTED 已驳回',
    `channel`      VARCHAR(16)              DEFAULT NULL COMMENT 'ALIPAY/WXPAY/BANK',
    `account`      VARCHAR(120)             DEFAULT NULL COMMENT '收款账户快照',
    `note`         VARCHAR(200)             DEFAULT NULL COMMENT '处理备注',
    `operator_id`  BIGINT UNSIGNED          DEFAULT NULL COMMENT '处理人（管理员）',
    `handle_time`  DATETIME                 DEFAULT NULL COMMENT '处理时间',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_singer_time` (`singer_id`, `create_time`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='收益提现申请';

-- 广告素材（SRS ADM-05 广告发布）
CREATE TABLE IF NOT EXISTS `t_ad_material`
(
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `title`            VARCHAR(80)     NOT NULL COMMENT '广告标题',
    `advertiser`       VARCHAR(80)              DEFAULT NULL COMMENT '广告主',
    `cover_url`        VARCHAR(255)             DEFAULT NULL COMMENT '素材图',
    `video_url`        VARCHAR(500)             DEFAULT NULL COMMENT '广告视频地址（后台本地上传）',
    `link_url`         VARCHAR(255)             DEFAULT NULL COMMENT '点击跳转地址',
    `duration_seconds` INT             NOT NULL DEFAULT 15 COMMENT '观看时长（秒，最少 15）',
    `status`           VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    `weight`           INT             NOT NULL DEFAULT 1 COMMENT '权重（越大越容易被选中）',
    `ad_type`          VARCHAR(16)     NOT NULL DEFAULT 'REWARD' COMMENT 'REWARD/BANNER/SPLASH',
    `budget_coin`      BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '投放预算（星币，按每次观看 1 星币计；0=不限）',
    `start_time`       DATETIME                 DEFAULT NULL COMMENT '投放开始时间',
    `end_time`         DATETIME                 DEFAULT NULL COMMENT '投放结束时间',
    `create_by`        BIGINT UNSIGNED          DEFAULT NULL COMMENT '创建人',
    `create_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='广告素材';

-- 广告观看记录 / 单曲解锁（SRS VIP-05 看广告免费听，BR-13）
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

-- 广告播放记录（观看满 15 秒才计一次有效播放，SRS ADM-05）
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

-- 歌手动态（SRS CRE-05 发布动态）
CREATE TABLE IF NOT EXISTS `t_moment`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '发布人（歌手账号）',
    `singer_id`   BIGINT UNSIGNED NOT NULL COMMENT '所属歌手',
    `singer_name` VARCHAR(80)              DEFAULT NULL COMMENT '歌手名快照',
    `content`     VARCHAR(500)    NOT NULL COMMENT '正文（1~500 字）',
    `images`      VARCHAR(2000)            DEFAULT NULL COMMENT '图片地址，逗号分隔，最多 9 张',
    `media_type`  VARCHAR(16)     NOT NULL DEFAULT 'IMAGE' COMMENT '媒体类型：IMAGE 图文 / VIDEO 视频',
    `video_url`   VARCHAR(500)             DEFAULT NULL COMMENT '视频地址（媒体类型为 VIDEO 时必填）',
    `song_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '关联歌曲',
    `song_title`  VARCHAR(120)             DEFAULT NULL COMMENT '关联歌曲名快照',
    `status`      VARCHAR(16)     NOT NULL DEFAULT 'PUBLISHED' COMMENT 'PUBLISHED/DELETED',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_singer_time` (`singer_id`, `create_time`),
    KEY `idx_user_time` (`user_id`, `create_time`),
    KEY `idx_status_time` (`status`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌手动态';

-- 推广委托（SRS CRE-06 委托平台进行宣传）
CREATE TABLE IF NOT EXISTS `t_promotion_apply`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '申请人（歌手账号）',
    `singer_id`    BIGINT UNSIGNED NOT NULL COMMENT '所属歌手',
    `title`        VARCHAR(80)     NOT NULL COMMENT '委托标题',
    `song_id`      BIGINT UNSIGNED NOT NULL COMMENT '推广歌曲',
    `song_title`   VARCHAR(120)             DEFAULT NULL COMMENT '歌曲名快照',
    `budget_coin`  BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '推广预算（星币）',
    `status`       VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    `note`         VARCHAR(200)             DEFAULT NULL COMMENT '歌手填写的说明',
    `handle_note`  VARCHAR(200)             DEFAULT NULL COMMENT '审核备注',
    `operator_id`  BIGINT UNSIGNED          DEFAULT NULL COMMENT '审核人',
    `handle_time`  DATETIME                 DEFAULT NULL COMMENT '审核时间',
    `trade_no`     VARCHAR(40)              DEFAULT NULL COMMENT '钱包扣费流水号（驳回退款复用）',
    `start_date`   DATE                     DEFAULT NULL COMMENT '投放开始日期',
    `end_date`     DATE                     DEFAULT NULL COMMENT '投放结束日期',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status_id` (`status`, `id`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='推广委托';

-- 歌曲 AI 审核记录：音乐人提交审核时自动生成，平台只看记录和结果
CREATE TABLE IF NOT EXISTS `music_song_ai_audit`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `level`       VARCHAR(20)     NOT NULL DEFAULT 'SKIPPED' COMMENT 'SAFE/SUSPECT/VIOLATION/SKIPPED',
    `reason`      VARCHAR(500)             DEFAULT NULL COMMENT '审核结论说明',
    `categories`  VARCHAR(255)             DEFAULT NULL COMMENT '违规类别，逗号分隔',
    `hit_word`    VARCHAR(100)             DEFAULT NULL COMMENT '命中的敏感词',
    `transcript`  TEXT                     DEFAULT NULL COMMENT '语音识别转写文本',
    `source`      VARCHAR(20)              DEFAULT NULL COMMENT '审核依据：STT/TITLE_LYRIC/SENSITIVE/NONE',
    `model`       VARCHAR(80)              DEFAULT NULL COMMENT '审核模型',
    `latency_ms`  INT                      DEFAULT NULL COMMENT '审核耗时（毫秒）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_song_time` (`song_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌曲 AI 审核记录';

-- 歌手关注关系：详情页「关注」按钮，粉丝数来自 cre_singer_info.follower_count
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

-- SRS PLAY-02：播放流水（逐次有效播放记录，作为播放量与收益结算依据）
CREATE TABLE IF NOT EXISTS `t_play_record`
(
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`        BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`        BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `singer_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '歌手ID（快照，便于结算）',
    `quality`        VARCHAR(16)     NOT NULL DEFAULT 'STANDARD' COMMENT '播放音质档位',
    `played_seconds` INT             NOT NULL DEFAULT 0 COMMENT '本次有效播放秒数',
    `is_valid_play`  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否构成有效播放（>=30% 时长）',
    `is_preview`     TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否为试听（试听不计播放量/收益）',
    `settled`        TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已纳入结算',
    `create_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_song_time` (`user_id`, `song_id`, `create_time`),
    KEY `idx_singer_time` (`singer_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='播放流水（逐次有效播放记录）';
