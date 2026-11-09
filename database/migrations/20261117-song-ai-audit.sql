-- 歌曲 AI 审核记录（音乐人提交审核时自动写入）
--
-- 背景：音乐人「提交审核」时后端自动调用 ai-service 复核音频/歌词，
-- 这里落一条记录，平台（后台「曲库内容」）只看审核记录和结果，是否通过由管理员决定。
--
-- 执行（一次性）：
--   scripts\apply-migrations.ps1

USE `fantasy_music`;

CREATE TABLE IF NOT EXISTS `music_song_ai_audit`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `song_id`     BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `level`       VARCHAR(20)     NOT NULL DEFAULT 'SKIPPED' COMMENT 'SAFE/SUSPECT/VIOLATION/SKIPPED',
    `reason`      VARCHAR(500)             DEFAULT NULL COMMENT '审核结论说明',
    `categories`  VARCHAR(255)             DEFAULT NULL COMMENT '违规类别，逗号分隔',
    `hit_word`    VARCHAR(100)             DEFAULT NULL COMMENT '命中的敏感词',
    `transcript`  TEXT                     DEFAULT NULL COMMENT '语音识别转写文本',
    `source`      VARCHAR(20)              DEFAULT NULL COMMENT '审核依据：STT/TITLE_LYRIC/SENSITIVE/NONE',
    `model`       VARCHAR(80)              DEFAULT NULL COMMENT '审核模型',
    `latency_ms`  INT                      DEFAULT NULL COMMENT '审核耗时（毫秒）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_song_time` (`song_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='歌曲 AI 审核记录';
