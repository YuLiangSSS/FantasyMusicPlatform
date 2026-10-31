-- ============================================================
-- VIP 订单接入支付宝沙箱 / 微信支付：补「第三方交易号」字段
--
-- 背景：原来只有模拟支付（MOCK），不需要对账；接入真实支付后，
-- 必须记录支付宝 trade_no / 微信 transaction_id，用于：
--   1. 回调幂等（同一笔交易重复通知只生效一次）
--   2. 与支付平台对账、排查「用户说付了但没到账」
--
-- 执行方式（服务器）：先备份，再执行
--   mysqldump -uroot -p --databases fantasy_music > /root/backup-before-trade-no.sql
--   mysql -uroot -p fantasy_music < 20261031-vip-order-trade-no.sql
--
-- 注意：MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，重复执行会报 1060，属正常。
-- ============================================================

ALTER TABLE `t_vip_order`
    ADD COLUMN `trade_no` VARCHAR(64) DEFAULT NULL
        COMMENT '第三方交易号（支付宝 trade_no / 微信 transaction_id）'
        AFTER `pay_time`;
