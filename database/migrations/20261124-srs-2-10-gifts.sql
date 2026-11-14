-- SRS 2.10 SET-01 打赏礼物目录与 50/50 分成
CREATE TABLE IF NOT EXISTS `t_gift`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `name`        VARCHAR(64)     NOT NULL COMMENT '礼物名称',
    `icon`        VARCHAR(32)              DEFAULT NULL COMMENT '礼物图标（emoji 或图片地址）',
    `price_coin`  BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '单价（星币）',
    `description` VARCHAR(200)             DEFAULT NULL COMMENT '礼物说明',
    `status`      VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    `sort_no`     INT             NOT NULL DEFAULT 0 COMMENT '排序号（越小越靠前）',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_status_sort` (`status`, `sort_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='打赏礼物目录';

INSERT INTO `t_gift` (`id`, `name`, `icon`, `price_coin`, `description`, `status`, `sort_no`)
VALUES (1, '星光', '🌟', 10, '一点点心意，点亮创作', 'ENABLED', 1),
       (2, '音符', '🎵', 50, '为旋律加一个音符', 'ENABLED', 2),
       (3, '麦克风', '🎤', 100, '把舞台交给 TA', 'ENABLED', 3),
       (4, '皇冠', '👑', 520, '加冕今日最佳', 'ENABLED', 4),
       (5, '火箭', '🚀', 1314, '送 TA 一首歌冲上云霄', 'ENABLED', 5)
ON DUPLICATE KEY UPDATE `name` = VALUES(`name`), `price_coin` = VALUES(`price_coin`), `icon` = VALUES(`icon`);

ALTER TABLE `t_tip`
    ADD COLUMN `gift_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '礼物ID（SRS SET-01 礼物目录）' AFTER `coins`,
    ADD COLUMN `gift_name` VARCHAR(64) DEFAULT NULL COMMENT '礼物名称快照' AFTER `gift_id`,
    ADD COLUMN `quantity` INT NOT NULL DEFAULT 1 COMMENT '礼物数量 1~99' AFTER `gift_name`;
