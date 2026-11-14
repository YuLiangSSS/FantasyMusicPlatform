-- SRS SOC-03：私信支持图片消息（content 存图片 URL），并区分消息类型
ALTER TABLE `t_social_message`
    MODIFY COLUMN `content` VARCHAR(500) NOT NULL COMMENT '私信内容（图片消息存 URL）',
    ADD COLUMN `type` VARCHAR(16) NOT NULL DEFAULT 'TEXT' COMMENT '消息类型：TEXT / IMAGE' AFTER `content`;
