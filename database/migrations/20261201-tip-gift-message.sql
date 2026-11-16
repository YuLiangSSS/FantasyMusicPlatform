-- SRS SET-01 / 2.9：打赏送礼播报与感谢回复
-- 1) 打赏人昵称快照，用于「送礼消息」公开展示；
-- 2) 歌手 / 送礼人的文字感谢回复（reply_*），支持在歌手主页公开展示。
ALTER TABLE `t_tip`
    ADD COLUMN `from_user_name` VARCHAR(64) DEFAULT NULL COMMENT '打赏人昵称快照（送礼播报展示）' AFTER `from_user_id`,
    ADD COLUMN `reply_content` VARCHAR(500) DEFAULT NULL COMMENT '歌手/送礼人的感谢回复' AFTER `remark`,
    ADD COLUMN `reply_by` BIGINT UNSIGNED DEFAULT NULL COMMENT '回复人用户ID' AFTER `reply_content`,
    ADD COLUMN `reply_by_name` VARCHAR(64) DEFAULT NULL COMMENT '回复人昵称快照' AFTER `reply_by`,
    ADD COLUMN `reply_time` DATETIME DEFAULT NULL COMMENT '回复时间' AFTER `reply_by_name`,
    ADD KEY `idx_time` (`create_time`);
