-- SRS 2.12 MSG-01：公告撤回（撤回后收件箱不再展示）
ALTER TABLE `t_notification`
    ADD COLUMN `notice_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '关联公告ID（t_notice.id，公告撤回）' AFTER `biz_id`,
    ADD KEY `idx_notice` (`notice_id`);
