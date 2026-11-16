-- SRS SOC-05：举报举证材料（最多 3 张截图）
ALTER TABLE `t_report`
    ADD COLUMN `evidence_urls` VARCHAR(1000) DEFAULT NULL COMMENT '举证材料图片地址，逗号分隔（最多 3 张）' AFTER `detail`;
