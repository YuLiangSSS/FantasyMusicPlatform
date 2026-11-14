-- SRS 2.9 CRE-02：歌曲语种字段
ALTER TABLE `music_song`
    ADD COLUMN `language` VARCHAR(20) DEFAULT NULL COMMENT '语种（SRS CRE-02）' AFTER `genre`;
