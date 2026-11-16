-- 关注歌手与关注账号统一（同一个人只有一段关注关系）
--
-- 背景：音乐人本质是「多了歌手身份的平台账号」，歌手关注记在 cre_singer_follow，
--       账号关注记在 t_user_follow。绑定账号的歌手（cre_singer_info.user_id 非空）
--       会同时在两张表里各存一条，导致「关注」列表里同一个人出现两行。
--
-- 处理：为历史数据补一条账号关注，之后新关注在业务代码里同步写入（幂等）。
-- 纯曲库歌手（user_id 为空）没有账号可关注，保持只写 cre_singer_follow。
-- 幂等：唯一键 uk_follow(user_id, target_id) + INSERT IGNORE，可重复执行。

INSERT IGNORE INTO t_user_follow (user_id, target_id)
SELECT f.user_id, s.user_id
FROM cre_singer_follow f
JOIN cre_singer_info s ON s.id = f.singer_id
WHERE s.user_id IS NOT NULL
  AND s.user_id <> f.user_id;
