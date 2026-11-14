-- SRS VIP-04：下载记录增加音质档位，并把「已购单曲」的离线有效期改为永久（expire_time = NULL）
ALTER TABLE `t_play_download_record`
    ADD COLUMN `quality` VARCHAR(16) NOT NULL DEFAULT 'STANDARD' COMMENT '音质档位：STANDARD/HQ/LOSSLESS' AFTER `expire_time`,
    MODIFY COLUMN `expire_time` DATETIME NULL COMMENT '离线有效期截止时间(VIP 30天/普通7天；已购单曲 NULL=永久)';
