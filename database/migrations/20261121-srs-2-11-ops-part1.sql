-- SRS 2.11 平台运营管理：歌曲冻结 / 用户冻结记录
-- ADM-02：歌曲冻结/解冻（冻结后从曲库与检索移除，冻结记录写入 music_song_audit）
ALTER TABLE `music_song`
    ADD COLUMN `freeze_status` TINYINT NOT NULL DEFAULT 0 COMMENT '冻结状态：0 正常/1 已冻结' AFTER `publish_status`,
    ADD COLUMN `freeze_reason` VARCHAR(200) DEFAULT NULL COMMENT '冻结原因' AFTER `freeze_status`,
    ADD COLUMN `freeze_time` DATETIME DEFAULT NULL COMMENT '冻结时间' AFTER `freeze_reason`,
    ADD COLUMN `freeze_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '冻结操作人' AFTER `freeze_time`;

-- ADM-03：用户冻结/解冻记录
CREATE TABLE IF NOT EXISTS `t_user_ban_record`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '被操作用户',
    `admin_id`    BIGINT UNSIGNED          DEFAULT NULL COMMENT '操作管理员',
    `action`      VARCHAR(16)     NOT NULL COMMENT 'BAN / UNBAN',
    `days`        INT             NOT NULL DEFAULT 0 COMMENT '封禁天数（0=永久；解封为 0）',
    `reason`      VARCHAR(200)             DEFAULT NULL COMMENT '封禁原因 / 解封备注',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户冻结解冻记录';
