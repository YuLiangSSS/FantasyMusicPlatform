-- SRS ADM-06：举报工单支持「核实中」与「合并处理」
-- 合并处理：重复举报并入主工单，merge_into_id 记录主工单号；状态新增 VERIFYING / MERGED。
ALTER TABLE `t_report`
    MODIFY COLUMN `status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING待处理/VERIFYING核实中/ACCEPTED已受理/REJECTED已驳回/MERGED已合并',
    ADD COLUMN `merge_into_id` BIGINT UNSIGNED DEFAULT NULL COMMENT '并入的主工单ID（合并处理）' AFTER `handle_time`;
