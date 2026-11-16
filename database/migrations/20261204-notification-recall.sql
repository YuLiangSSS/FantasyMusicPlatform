-- SRS MSG-01：单条消息撤回
ALTER TABLE `t_notification`
    ADD COLUMN `is_recalled` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否已撤回' AFTER `is_deleted`,
    ADD COLUMN `recall_time` DATETIME DEFAULT NULL COMMENT '撤回时间' AFTER `is_recalled`;
