-- SRS SOC-05 提交举报 / ADM-06 举报处理：内容举报工单表
--
-- 应用场景：用户对歌曲 / 评论 / 用户提交举报，后台受理或驳回后通知举报人。
-- 本脚本可重复执行（CREATE TABLE IF NOT EXISTS），新库由 fantasy-library-service
-- 启动时的 db/schema.sql 自动建表，此处为已有库的一次性升级路径。

USE `fantasy_music`;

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
    `status`         VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING待处理/ACCEPTED已受理/REJECTED已驳回',
    `handler_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '处理人ID',
    `handle_note`    VARCHAR(500)             DEFAULT NULL COMMENT '处理备注',
    `handle_time`    DATETIME                 DEFAULT NULL COMMENT '处理时间',
    `create_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status_id` (`status`, `id`),
    KEY `idx_reporter_time` (`reporter_id`, `create_time`),
    KEY `idx_target` (`target_type`, `target_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='内容举报工单';
