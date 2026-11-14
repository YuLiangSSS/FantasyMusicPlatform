-- SRS SET-03：收益分成规则配置 + 账单分成说明
-- 1) 新增 t_share_rule：打赏 / 购曲 / 会员费 / 广告四类收入的分成比例可后台配置；
-- 2) t_singer_income 增加 remark（会员收听平分 / 广告分成的计算口径说明），扩展 biz_type 注释。
CREATE TABLE IF NOT EXISTS `t_share_rule`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `rule_type`    VARCHAR(16)     NOT NULL COMMENT '收入类型：TIP 打赏 / PURCHASE 购曲 / MEMBERSHIP 会员费 / AD 广告',
    `rule_name`    VARCHAR(32)     NOT NULL COMMENT '规则名称',
    `rate_percent` INT             NOT NULL DEFAULT 50 COMMENT '创作者分成比例（0~100，百分数）',
    `description`  VARCHAR(200)             DEFAULT NULL COMMENT '规则说明',
    `update_by`    BIGINT UNSIGNED          DEFAULT NULL COMMENT '最后修改人（管理员）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_rule_type` (`rule_type`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='收益分成规则';

INSERT INTO `t_share_rule` (`rule_type`, `rule_name`, `rate_percent`, `description`)
VALUES ('TIP', '打赏分成', 50, '观众打赏星币，歌手与平台各 50%'),
       ('PURCHASE', '购曲分成', 70, '付费单曲成交价，歌手 70%、平台 30%'),
       ('MEMBERSHIP', '会员费分成', 50, '会员费收入按当月会员收听占比平分给歌手，歌手合计 50%'),
       ('AD', '广告分成', 50, '广告观看收入按当月播放占比分给歌手，歌手合计 50%')
ON DUPLICATE KEY UPDATE `rule_name` = VALUES(`rule_name`), `description` = VALUES(`description`);

ALTER TABLE `t_singer_income`
    MODIFY COLUMN `biz_type` VARCHAR(16) NOT NULL COMMENT '收入来源：TIP 打赏 / PURCHASE 购曲 / MEMBERSHIP 会员收听平分 / AD 广告分成',
    ADD COLUMN `remark` VARCHAR(200) DEFAULT NULL COMMENT '分成口径说明（如会员收听占比）' AFTER `settle_time`;
