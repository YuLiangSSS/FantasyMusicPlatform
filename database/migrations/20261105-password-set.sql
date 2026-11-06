-- 2026-11-05 登录密码「是否设置过」标记（password_set）
--
-- 背景：短信 / 邮箱验证码登录支持自动建号，这类账号的 password 列写入的是一个随机 BCrypt 值
-- （数据库 NOT NULL 限制），用户本人从不知道这个密码。之前 UserVO.hasPassword 直接用
-- 「password 列非空」判断，于是这类账号在「隐私与安全」页显示成「登录密码已设置」，
-- 改密又必须先输入原密码 —— 用户被永久卡住。
--
-- 执行（一次性）：
--   scripts\apply-migrations.ps1
--   （或手工：mysql> USE fantasy_music; SOURCE database/migrations/20261105-password-set.sql;）
--
-- 说明：
--   * password_set = 1：用户设置过密码，改密必须校验原密码（默认值，对存量账号保持原行为）；
--   * password_set = 0：验证码自动建号，允许在已登录状态下免原密码直接设置一次。
--
-- 存量账号只做保守回填：短信建号的用户名规则是 `u + 手机号`（uniquePhoneUsername），可以安全识别。
-- 邮箱建号的用户名是「邮箱 @ 前面部分」，与用户手工把用户名起成邮箱前缀的情况无法区分，
-- 所以不做批量回填；这类存量账号请用「忘记密码」（邮箱验证码）重置，或由管理员按用户名单独标记：
--   UPDATE `t_user` SET `password_set` = 0 WHERE `username` = 'xxx';

ALTER TABLE `t_user`
    ADD COLUMN `password_set` TINYINT(1) NOT NULL DEFAULT 1
        COMMENT '是否设置过登录密码：短信/邮箱验证码自动建号为 0（此时改密不需要原密码）'
        AFTER `password`;

UPDATE `t_user`
SET `password_set` = 0
WHERE `phone` IS NOT NULL
  AND `username` = CONCAT('u', `phone`);

-- 自检：
-- SELECT username, email, phone, password_set FROM t_user ORDER BY id;
