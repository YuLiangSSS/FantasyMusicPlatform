-- SRS CRE-05 发布动态 / CRE-06 委托平台进行宣传
--
-- 动态：歌手发布图文内容（最多 9 图、可关联自己的作品），前台歌手主页与动态流展示，
--       只能删除自己的动态（逻辑删除 status=DELETED）。
-- 推广委托：歌手选一首自己的作品、填预算（≥100 星币）提交；提交时扣预算，
--       管理员审核通过即投放，驳回则原路退款（钱包内部入账）。
--
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS）；新库由 fantasy-music-service
-- 启动时的 db/schema.sql 自动建。

USE `fantasy_music`;

CREATE TABLE IF NOT EXISTS `t_moment`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '发布人（歌手账号）',
    `singer_id`   BIGINT UNSIGNED NOT NULL COMMENT '所属歌手',
    `singer_name` VARCHAR(80)              DEFAULT NULL COMMENT '歌手名快照',
    `content`     VARCHAR(1000)   NOT NULL COMMENT '正文（1~1000 字）',
    `images`      VARCHAR(2000)            DEFAULT NULL COMMENT '图片地址，逗号分隔，最多 9 张',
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
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status_id` (`status`, `id`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='推广委托';
