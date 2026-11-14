-- SRS VIP-01：充值赠送活动（可配置，按充值星币数匹配当前生效活动）
CREATE TABLE IF NOT EXISTS `t_recharge_promotion`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `name`        VARCHAR(64)     NOT NULL COMMENT '活动名称',
    `min_coins`   INT UNSIGNED    NOT NULL COMMENT '满足条件的最低充值星币数',
    `bonus_coins` INT UNSIGNED    NOT NULL COMMENT '赠送星币数',
    `start_time`  DATETIME        NULL COMMENT '开始时间（NULL 表示立即生效）',
    `end_time`    DATETIME        NULL COMMENT '结束时间（NULL 表示长期有效）',
    `enabled`     TINYINT         NOT NULL DEFAULT 1 COMMENT '0 停用 / 1 启用',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_enabled_min` (`enabled`, `min_coins`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='充值赠送活动';

-- SRS VIP-02：VIP 套餐入库存档（支持上下架、按月粒度）
CREATE TABLE IF NOT EXISTS `t_vip_plan`
(
    `id`          BIGINT UNSIGNED NOT NULL COMMENT '套餐ID（沿用 101/102/... 编码）',
    `name`        VARCHAR(64)     NOT NULL COMMENT '套餐名称',
    `tier`        VARCHAR(16)     NOT NULL DEFAULT 'VIP' COMMENT 'VIP / SVIP',
    `days`        INT UNSIGNED    NOT NULL COMMENT '有效天数',
    `months`      INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '按月粒度：1/3/6/12，0 表示按天',
    `price`       DECIMAL(10, 2)  NOT NULL COMMENT '现价',
    `badge`       VARCHAR(16)     NULL COMMENT '角标：尝鲜/热门/超值/最划算',
    `recommended` TINYINT         NOT NULL DEFAULT 0 COMMENT '是否推荐',
    `enabled`     TINYINT         NOT NULL DEFAULT 1 COMMENT '0 已下架 / 1 在售',
    `sort`        INT             NOT NULL DEFAULT 0 COMMENT '排序（小的在前）',
    `description` VARCHAR(255)    NULL COMMENT '一句话权益说明',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='VIP 套餐';

-- SRS VIP-02：亲密关系会员（把 VIP 权益共享给好友）
CREATE TABLE IF NOT EXISTS `t_vip_share`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `owner_id`    BIGINT UNSIGNED NOT NULL COMMENT '邀请人（VIP 持有者）',
    `partner_id`  BIGINT UNSIGNED NULL COMMENT '接受邀请的好友',
    `code`        CHAR(8)         NOT NULL COMMENT '邀请码',
    `status`      VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / ACTIVE / REVOKED',
    `accept_time` DATETIME        NULL COMMENT '接受时间',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_code` (`code`),
    KEY `idx_owner` (`owner_id`, `status`),
    KEY `idx_partner` (`partner_id`, `status`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='VIP 亲密关系共享';

INSERT INTO `t_vip_plan` (`id`, `name`, `tier`, `days`, `months`, `price`, `badge`, `recommended`, `enabled`, `sort`, `description`)
VALUES (101, '7 天体验卡', 'VIP', 7, 0, 6.00, '尝鲜', 0, 1, 10, '7 天会员曲库 + 金色头像挂件，先尝一口会员的甜'),
       (102, '30 天月卡', 'VIP', 30, 1, 18.00, '热门', 1, 1, 20, '30 天会员曲库、金色头像挂件与 30 天离线下载'),
       (103, '90 天季卡', 'VIP', 90, 3, 45.00, '超值', 0, 1, 30, '90 天普通会员权益，比月卡更划算'),
       (104, '365 天年卡', 'VIP', 365, 12, 168.00, '最划算', 0, 1, 40, '365 天普通会员权益，并享专属客服'),
       (201, '7 天体验卡', 'SVIP', 7, 0, 12.00, '尝鲜', 0, 1, 50, '7 天超级会员曲库 + 极光幻境头像挂件'),
       (202, '30 天月卡', 'SVIP', 30, 1, 30.00, '热门', 1, 1, 60, '30 天超级会员曲库、极光挂件与 90 天离线下载'),
       (203, '90 天季卡', 'SVIP', 90, 3, 78.00, '超值', 0, 1, 70, '90 天超级会员全部权益，比月卡更划算'),
       (204, '365 天年卡', 'SVIP', 365, 12, 258.00, '最划算', 0, 1, 80, '365 天超级会员全部权益，并享最高优先级客服')
ON DUPLICATE KEY UPDATE `name` = VALUES(`name`), `tier` = VALUES(`tier`), `days` = VALUES(`days`),
                        `months` = VALUES(`months`), `price` = VALUES(`price`);

INSERT INTO `t_recharge_promotion` (`name`, `min_coins`, `bonus_coins`, `enabled`)
SELECT '充值满 1000 星币送 100', 1000, 100, 1
WHERE NOT EXISTS (SELECT 1 FROM `t_recharge_promotion`);
