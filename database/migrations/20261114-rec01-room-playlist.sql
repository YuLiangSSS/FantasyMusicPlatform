-- SRS REC-01：一起听房间可绑定歌单，按歌单顺序播放
ALTER TABLE `t_listen_room`
    ADD COLUMN `playlist_id`    BIGINT UNSIGNED NULL COMMENT '绑定的歌单ID（NULL 表示单曲模式）' AFTER `member_limit`,
    ADD COLUMN `playlist_title` VARCHAR(64)     NULL COMMENT '歌单名称' AFTER `playlist_id`,
    ADD COLUMN `playlist_song_ids` TEXT         NULL COMMENT '歌单歌曲ID（逗号分隔，按播放顺序）' AFTER `playlist_title`,
    ADD COLUMN `playlist_index` INT             NOT NULL DEFAULT 0 COMMENT '当前播放到第几首（从 0 开始）' AFTER `playlist_song_ids`;
