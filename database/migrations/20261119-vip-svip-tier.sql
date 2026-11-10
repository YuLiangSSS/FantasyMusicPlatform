-- VIP 分级（普通 VIP / 超级 SVIP）
--
-- 背景：此前会员只有单级 VIP，song_level=2（超级会员）也被当作普通 VIP 放行。
-- 本次新增订单等级字段；用户等级继续复用 t_user.vip_type（值为 NORMAL/EXPERIENCE/VIP/SVIP），
-- 不新增用户字段，历史 VIP 数据无需回填。
--
-- 执行（一次性）：
--   scripts\apply-migrations.ps1

USE `fantasy_music`;

ALTER TABLE `t_user`
    MODIFY COLUMN `vip_type` VARCHAR(20) NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/EXPERIENCE/VIP/SVIP';

ALTER TABLE `t_vip_order`
    ADD COLUMN `tier` VARCHAR(10) NOT NULL DEFAULT 'VIP' COMMENT 'VIP（普通）/ SVIP（超级）' AFTER `plan_name`;

UPDATE `t_vip_order` SET `tier` = 'VIP' WHERE `tier` IS NULL OR `tier` = '';
