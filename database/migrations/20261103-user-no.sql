-- 2026-11-03 用户对外 ID（user_no）
--
-- 背景：好友与私信页面支持「按 ID 搜人」，需要一个注册时自动生成、全局唯一、
-- 可以公开的短 ID（主键 id 是自增的，不适合对外展示）。
--
-- 执行（一次性，按顺序）：
--   mysql> USE fantasy_music;
--   mysql> SOURCE database/migrations/20261103-user-no.sql;
--
-- 说明：
--   * 新注册用户由用户服务在注册事务里自动分配 8 位数字（10000000-99999999）。
--   * 存量用户统一按「10000000 + id」补号，保证唯一且稳定。
--   * user_no 允许 NULL，唯一索引允许多个 NULL，因此补号前不影响已有数据。

ALTER TABLE `t_user`
    ADD COLUMN `user_no` VARCHAR(12) DEFAULT NULL COMMENT '对外用户ID（注册时自动生成的 8 位数字，可搜索）' AFTER `id`;

ALTER TABLE `t_user`
    ADD UNIQUE KEY `uk_user_no` (`user_no`);

UPDATE `t_user`
SET `user_no` = CAST(10000000 + `id` AS CHAR)
WHERE `user_no` IS NULL;

-- 自检：应返回 0 行
-- SELECT id, username FROM t_user WHERE user_no IS NULL;
-- 自检：user_no 数量应等于用户总数
-- SELECT COUNT(*) AS total, COUNT(DISTINCT user_no) AS distinct_no FROM t_user;
