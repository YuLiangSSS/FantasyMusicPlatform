-- 2026-11-06 歌手即用户：cre_singer_info 关联用户 + ARTIST 角色
--
-- 需求口径（需求说明书 2.9 创作者中心 / 2.7 关注歌手）：歌手本质上就是平台用户，
-- 只是多了一个「音乐人」身份，因此：
--   * cre_singer_info.user_id 指向 t_user.id（唯一），用于「登录用户 → 自己的歌手资料」；
--   * t_user.role 增加 ARTIST（USER / ARTIST / ADMIN / TESTER），歌手专属功能（创作者中心）按它判权；
--   * 关注歌手时更新 cre_singer_info.follower_count（沿用 soc_follow 的关注关系）。
--
-- 存量数据：历史歌手是纯曲库资料、没有对应账号，user_id 保持 NULL；
-- 这些歌手仍可在后台维护，只是没有创作者中心。用户主动「成为音乐人」后会补上 user_id。
--
-- 执行：scripts\apply-migrations.ps1

ALTER TABLE `cre_singer_info`
    ADD COLUMN `user_id` BIGINT UNSIGNED DEFAULT NULL
        COMMENT '关联的用户ID（歌手即用户，可为空表示纯曲库歌手）'
        AFTER `id`;

ALTER TABLE `cre_singer_info`
    ADD UNIQUE KEY `uk_user_id` (`user_id`);

-- 便于按用户查自己的歌手资料
-- （uk_user_id 已可命中等值查询，这里不再额外建索引）
