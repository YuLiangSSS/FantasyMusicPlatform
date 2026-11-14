-- SRS 2.11 ADM-04 信息推送发布：公告草稿与定向群体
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
