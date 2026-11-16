-- SRS 2.3 账号与权限 / 2.4 音乐检索与播放 / 2.5 收藏与歌单 差异补齐
-- 执行（一次性）：scripts\apply-migrations.ps1   （脚本按文件名记录，不会重复执行，可放心提交）
-- 说明：MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，故本文件为一次性非幂等迁移，务必用 apply-migrations.ps1 执行。

USE `fantasy_music`;

-- ---------------------------------------------------------------- 2.3 账号与权限

-- ACC-01 记住登录（30 天）/ ACC-04 改密后旧令牌失效：用户令牌版本号
ALTER TABLE `t_user`
    ADD COLUMN `token_version` INT NOT NULL DEFAULT 0 COMMENT '令牌版本号：改密/重置密码后自增，旧 JWT 立即失效' AFTER `warning_count`;

-- ACC-03 昵称全站唯一：加索引兜底查询（应用层强校验，历史重名不阻断迁移）
ALTER TABLE `t_user`
    ADD INDEX `idx_nickname` (`nickname`);

-- ACC-05 轻量实名：用户实名信息（收款账户一致性校验）
ALTER TABLE `t_user`
    ADD COLUMN `real_name` VARCHAR(32) DEFAULT NULL COMMENT '实名姓名（收款账户一致性校验用）' AFTER `phone`,
    ADD COLUMN `id_card_no_enc` VARCHAR(128) DEFAULT NULL COMMENT '实名证件号（AES 加密存储）' AFTER `real_name`;

-- ACC-03 音质偏好设置
ALTER TABLE `t_user_settings`
    ADD COLUMN `preferred_quality` VARCHAR(16) NOT NULL DEFAULT 'STANDARD' COMMENT '默认音质偏好：STANDARD/HQ/LOSSLESS' AFTER `notify_system`;

-- ACC-05 收款账户：AES 加密存储 + 每渠道仅 1 个
ALTER TABLE `t_user_third_account`
    ADD COLUMN `account_no_hash` VARCHAR(64) DEFAULT NULL COMMENT '收款账号 SHA-256 摘要（去重比对用，避免明文比较）' AFTER `account_no`;
-- 移除旧唯一键，改为每渠道唯一（user_id, channel）
ALTER TABLE `t_user_third_account`
    DROP INDEX `uk_user_channel_account`;
ALTER TABLE `t_user_third_account`
    ADD UNIQUE KEY `uk_user_channel` (`user_id`, `channel`);

-- ---------------------------------------------------------------- 2.5 收藏与歌单

-- PL-01 收藏来源场景
ALTER TABLE `t_favorite`
    ADD COLUMN `source_scene` VARCHAR(20) NOT NULL DEFAULT 'SEARCH' COMMENT '收藏来源场景：SEARCH/RECOMMEND/PLAYLIST/PLAYER/OTHER' AFTER `song_id`;

-- PL-02 不感兴趣：作用域 + 过期时间
ALTER TABLE `t_user_dislike`
    ADD COLUMN `scope` VARCHAR(16) NOT NULL DEFAULT 'SONG' COMMENT '屏蔽作用域：SONG单曲/ARTIST歌手' AFTER `artist_id`,
    ADD COLUMN `expire_time` DATETIME DEFAULT NULL COMMENT '失效时间（NULL=永久屏蔽）' AFTER `scope`;

-- PL-03 歌单标签 + 同名校验
ALTER TABLE `t_playlist`
    ADD COLUMN `tags` VARCHAR(200) DEFAULT NULL COMMENT '标签，逗号分隔，最多 3 个' AFTER `description`;
ALTER TABLE `t_playlist`
    ADD UNIQUE KEY `uk_user_name` (`user_id`, `name`);

-- ---------------------------------------------------------------- 2.4 音乐检索与播放

-- PLAY-02 播放流水（有效播放判定 + 收益结算依据）
CREATE TABLE IF NOT EXISTS `t_play_record`
(
    `id`             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`        BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `song_id`        BIGINT UNSIGNED NOT NULL COMMENT '歌曲ID',
    `singer_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '歌手ID（快照，便于结算）',
    `quality`        VARCHAR(16)     NOT NULL DEFAULT 'STANDARD' COMMENT '播放音质档位',
    `played_seconds` INT             NOT NULL DEFAULT 0 COMMENT '本次有效播放秒数',
    `is_valid_play`  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否构成有效播放（≥30% 时长）',
    `is_preview`     TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否为试听（试听不计播放量/收益）',
    `settled`        TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已纳入结算',
    `create_time`    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_song_time` (`user_id`, `song_id`, `create_time`),
    KEY `idx_singer_time` (`singer_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='播放流水（逐次有效播放记录）';
