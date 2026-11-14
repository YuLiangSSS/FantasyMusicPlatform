-- SRS CRE-05：动态支持图文 / 视频
-- 正文上限按文档收敛到 500 字；新增 media_type 与 video_url，视频动态必须带视频地址。
ALTER TABLE `t_moment`
    MODIFY COLUMN `content` VARCHAR(500) NOT NULL COMMENT '正文（1~500 字）',
    ADD COLUMN `media_type` VARCHAR(16) NOT NULL DEFAULT 'IMAGE' COMMENT '媒体类型：IMAGE 图文 / VIDEO 视频' AFTER `images`,
    ADD COLUMN `video_url` VARCHAR(500) DEFAULT NULL COMMENT '视频地址（媒体类型为 VIDEO 时必填）' AFTER `media_type`;
