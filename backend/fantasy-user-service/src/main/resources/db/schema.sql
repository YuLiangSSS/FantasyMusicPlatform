-- 幻乐 Fantasy Music：用户数据表（MySQL）
CREATE TABLE IF NOT EXISTS `t_user`
(
    `id`                   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '用户ID（主键，内部使用）',
    `user_no`              VARCHAR(12)              DEFAULT NULL COMMENT '对外用户ID（注册时自动生成的 8 位数字，可搜索）',
    `username`             VARCHAR(32)     NOT NULL COMMENT '用户名',
    `password`             VARCHAR(100)    NOT NULL COMMENT 'BCrypt 密码',
    `password_set`         TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '是否设置过登录密码：短信/邮箱验证码自动建号为 0（此时改密不需要原密码）',
    `nickname`             VARCHAR(32)     NOT NULL COMMENT '昵称',
    `avatar_url`           VARCHAR(255)             DEFAULT NULL COMMENT '头像',
    `signature`            VARCHAR(200)             DEFAULT NULL COMMENT '个性签名',
    `gender`               VARCHAR(10)     NOT NULL DEFAULT 'UNKNOWN' COMMENT 'MALE/FEMALE/UNKNOWN',
    `birthday`             DATE                     DEFAULT NULL COMMENT '生日',
    `email`                VARCHAR(100)             DEFAULT NULL COMMENT '邮箱',
    `phone`                VARCHAR(20)              DEFAULT NULL COMMENT '手机号',
    `real_name`            VARCHAR(32)              DEFAULT NULL COMMENT '实名姓名（收款账户一致性校验用）',
    `id_card_no_enc`       VARCHAR(128)             DEFAULT NULL COMMENT '实名证件号（AES 加密存储）',
    `role`                 VARCHAR(20)     NOT NULL DEFAULT 'USER' COMMENT 'USER/ADMIN',
    `status`               VARCHAR(20)     NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/BANNED/PERMANENT_BANNED',
    `ban_end_time`         DATETIME                 DEFAULT NULL COMMENT '解封时间',
    `warning_count`        INT             NOT NULL DEFAULT 0 COMMENT '违规警告次数',
    `token_version`        INT             NOT NULL DEFAULT 0 COMMENT '令牌版本号：改密/重置密码后自增，旧 JWT 立即失效',
    `vip_type`             VARCHAR(20)     NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/EXPERIENCE/VIP/SVIP',
    `vip_expire_time`      DATETIME                 DEFAULT NULL COMMENT 'VIP 到期时间',
    `current_player_skin`  BIGINT                   DEFAULT NULL COMMENT '当前播放器装扮',
    `current_profile_skin` BIGINT                   DEFAULT NULL COMMENT '当前主页装扮',
    `create_time`          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_no` (`user_no`),
    UNIQUE KEY `uk_username` (`username`),
    UNIQUE KEY `uk_email` (`email`),
    UNIQUE KEY `uk_phone` (`phone`),
    KEY `idx_nickname` (`nickname`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户表';

-- VIP 会员订单表（VIP 会员与模拟支付体系）
CREATE TABLE IF NOT EXISTS `t_vip_order`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `order_no`    VARCHAR(40)     NOT NULL COMMENT '订单号',
    `user_id`     BIGINT UNSIGNED NOT NULL,
    `plan_id`     BIGINT          NOT NULL,
    `plan_name`   VARCHAR(40)     NOT NULL,
    `tier`        VARCHAR(10)     NOT NULL DEFAULT 'VIP' COMMENT 'VIP（普通）/ SVIP（超级）',
    `days`        INT             NOT NULL,
    `price`       DECIMAL(10, 2)  NOT NULL,
    `status`      VARCHAR(20)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/CANCELLED',
    `pay_method`  VARCHAR(20)              DEFAULT NULL COMMENT 'MOCK/ALIPAY/WXPAY',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `pay_time`    DATETIME                 DEFAULT NULL,
    `trade_no`    VARCHAR(64)              DEFAULT NULL COMMENT '第三方交易号（支付宝 trade_no / 微信 transaction_id）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='VIP 订单表';

-- 消息通知偏好（后续「消息接收管理」故事使用）
CREATE TABLE IF NOT EXISTS `t_user_settings`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL,
    `notify_comment` TINYINT(1)     NOT NULL DEFAULT 1,
    `notify_like`   TINYINT(1)      NOT NULL DEFAULT 1,
    `notify_follow` TINYINT(1)      NOT NULL DEFAULT 1,
    `notify_msg`    TINYINT(1)      NOT NULL DEFAULT 1,
    `notify_system` TINYINT(1)      NOT NULL DEFAULT 1,
    `preferred_quality` VARCHAR(16) NOT NULL DEFAULT 'STANDARD' COMMENT '默认音质偏好：STANDARD/HQ/LOSSLESS',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user` (`user_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户设置表';

-- 永久封禁申诉（申诉系统）
CREATE TABLE IF NOT EXISTS `t_appeal`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL COMMENT '申诉用户ID',
    `ban_reason`    VARCHAR(200)             DEFAULT NULL COMMENT '封禁原因快照（提交时记录）',
    `reason`        VARCHAR(500)   NOT NULL COMMENT '申诉理由（10-500 字）',
    `evidence_urls` VARCHAR(1000)            DEFAULT NULL COMMENT '凭证图片URL（JSON 数组，最多 3 张）',
    `status`        VARCHAR(20)    NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
    `reject_reason` VARCHAR(200)            DEFAULT NULL COMMENT '驳回理由',
    `handler_id`    BIGINT UNSIGNED          DEFAULT NULL COMMENT '处理人（管理员）ID',
    `handle_time`   DATETIME                 DEFAULT NULL COMMENT '处理时间',
    `create_time`   DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`   DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user` (`user_id`),
    KEY `idx_status_time` (`status`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='封禁申诉表';

-- 用户冻结 / 解冻记录（SRS ADM-03）：每次封禁、解封都写一条，供后台查询历史与留痕
CREATE TABLE IF NOT EXISTS `t_user_ban_record`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '被操作用户',
    `admin_id`    BIGINT UNSIGNED          DEFAULT NULL COMMENT '操作管理员',
    `action`      VARCHAR(16)     NOT NULL COMMENT 'BAN / UNBAN',
    `days`        INT             NOT NULL DEFAULT 0 COMMENT '封禁天数（0=永久；解封为 0）',
    `reason`      VARCHAR(200)             DEFAULT NULL COMMENT '封禁原因 / 解封备注',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='用户冻结解冻记录';

-- 说明：不再在建库脚本里插入演示管理员 admin/admin123456。
-- 默认管理员属于「公开口令」，生产部署一启动就存在等于留后门；
-- 本地/演示环境由 DevAccountBootstrap 在非 prod 启动时补建（账号 admin / 密码 admin123456），
-- 生产环境请用 scripts/seed_vip_accounts.py 或后台手工创建第一个管理员。

-- 星币（COIN）钱包建表，MySQL 版本
-- 由 database/migrations/20261101-coin-wallet.sql 复制而来，供 schema.sql / 重置脚本使用
CREATE TABLE IF NOT EXISTS `t_wallet`
(
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `balance`     BIGINT          NOT NULL DEFAULT 0 COMMENT '星币余额',
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='星币钱包';

CREATE TABLE IF NOT EXISTS `t_wallet_tx`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `change_type`   VARCHAR(20)     NOT NULL COMMENT 'RECHARGE/SPEND/WITHDRAW/REFUND',
    `coins`         BIGINT          NOT NULL COMMENT '变动星币数（正数入账，负数出账）',
    `balance_after` BIGINT          NOT NULL COMMENT '变动后余额',
    `biz_no`        VARCHAR(40)              DEFAULT NULL COMMENT '关联订单号',
    `remark`        VARCHAR(100)             DEFAULT NULL COMMENT '备注',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='星币流水';

CREATE TABLE IF NOT EXISTS `t_coin_order`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `order_no`    VARCHAR(40)     NOT NULL COMMENT '订单号（COIN 前缀=充值，WD 前缀=提现）',
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `type`        VARCHAR(20)     NOT NULL COMMENT 'RECHARGE/WITHDRAW',
    `account_type` VARCHAR(16)    NOT NULL DEFAULT 'WALLET' COMMENT '资金来源：WALLET 星币钱包 / REWARD 签到收益',
    `coins`       BIGINT          NOT NULL COMMENT '星币数量',
    `amount`      DECIMAL(10, 2)  NOT NULL COMMENT '对应金额（元，1 元 = 100 星币）',
    `status`      VARCHAR(20)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/CANCELLED',
    `channel`     VARCHAR(20)              DEFAULT NULL COMMENT 'ALIPAY/WXPAY(MOCK 表示模拟)',
    `trade_no`    VARCHAR(64)              DEFAULT NULL COMMENT '第三方交易号',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `pay_time`    DATETIME                 DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='星币充值/提现订单';

-- 第三方收款账户绑定表（SVC-01：支付宝 / 微信 / 银行卡收款账户管理，银行卡为演示用途）
CREATE TABLE IF NOT EXISTS `t_user_third_account`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `channel`      VARCHAR(20)     NOT NULL COMMENT '收款渠道：ALIPAY/WECHAT/BANK',
    `bank_name`    VARCHAR(64)              DEFAULT NULL COMMENT '开户行（仅银行卡渠道，演示用途）',
    `account_name` VARCHAR(64)     NOT NULL COMMENT '收款人姓名',
    `account_no`   VARCHAR(255)    NOT NULL COMMENT '收款账号（AES 加密存储，展示时脱敏）',
    `account_no_hash` VARCHAR(64)   DEFAULT NULL COMMENT '收款账号 SHA-256 摘要（去重比对用）',
    `is_default`   TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否默认账户（首个绑定自动设默认）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_channel` (`user_id`, `channel`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='第三方收款账户绑定表';

-- 后台操作审计日志表（SVC-01：管理员关键操作留痕）
CREATE TABLE IF NOT EXISTS `t_audit_log`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `operator_id`   BIGINT UNSIGNED          DEFAULT NULL COMMENT '操作人用户ID',
    `operator_name` VARCHAR(32)              DEFAULT NULL COMMENT '操作人用户名快照',
    `action`        VARCHAR(40)     NOT NULL COMMENT '动作：BAN_USER/UNBAN_USER/HANDLE_APPEAL/PUBLISH_ANNOUNCEMENT',
    `target_type`   VARCHAR(20)              DEFAULT NULL COMMENT '对象类型：USER/APPEAL/NOTICE',
    `target_id`     BIGINT UNSIGNED          DEFAULT NULL COMMENT '对象ID',
    `detail`        VARCHAR(500)             DEFAULT NULL COMMENT '操作详情',
    `ip`            VARCHAR(64)              DEFAULT NULL COMMENT '操作来源 IP（尽力记录）',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_operator_time` (`operator_id`, `create_time`),
    KEY `idx_action_time` (`action`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='后台操作审计日志表';

-- 每日签到记录表（SRS 2.12 UC-MSG-02：每日签到与代币奖励发放，每用户每天一条）
CREATE TABLE IF NOT EXISTS `t_sign_in_record`
(
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`         BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `sign_date`       DATE            NOT NULL COMMENT '签到日期',
    `reward_coins`    BIGINT          NOT NULL DEFAULT 0 COMMENT '本次奖励星币数（基础奖励 + 连续签到达标奖励）',
    `continuous_days` INT             NOT NULL DEFAULT 1 COMMENT '截至当天的连续签到天数',
    `sign_ip`         VARCHAR(64)              DEFAULT NULL COMMENT '签到来源 IP（风控留痕）',
    `reward_trans_no` VARCHAR(64)              DEFAULT NULL COMMENT '奖励流水号（t_reward_tx.biz_no）',
    `create_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_date` (`user_id`, `sign_date`),
    KEY `idx_user_time` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='每日签到记录表';

-- 用户签到收益账户（与星币钱包分离：签到奖励计入这里，也只能从这里提现）
CREATE TABLE IF NOT EXISTS `t_reward_account`
(
    `user_id`      BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `balance`      BIGINT          NOT NULL DEFAULT 0 COMMENT '签到收益余额（星币）',
    `total_earned` BIGINT          NOT NULL DEFAULT 0 COMMENT '累计获得（星币）',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='用户签到收益账户（与星币钱包分离）';

-- 签到收益流水（签到入账 / 提现扣减）
CREATE TABLE IF NOT EXISTS `t_reward_tx`
(
    `id`            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`       BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `type`          VARCHAR(16)     NOT NULL COMMENT 'SIGNIN 签到入账 / WITHDRAW 提现扣减',
    `coins`         BIGINT          NOT NULL COMMENT '变动星币数（入账为正、提现为负）',
    `balance_after` BIGINT          NOT NULL DEFAULT 0 COMMENT '变动后签到收益余额',
    `biz_no`        VARCHAR(40)              DEFAULT NULL COMMENT '业务流水号（签到按用户+日期幂等）',
    `remark`        VARCHAR(200)             DEFAULT NULL COMMENT '说明',
    `create_time`   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_time` (`user_id`, `create_time`),
    KEY `idx_biz_no` (`biz_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='签到收益流水';

-- ============================================================
-- 关注 / 好友 / 私信
--
-- 规则：
--   * 关注是单向的；A 关注 B 且 B 也关注 A ⇒ 好友（互关）
--   * 好友之间私信无限制
--   * 非好友（单关或没关注）：只有当会话里最后一条消息是对方发的（即对方已回复）时才能再发一条，
--     也就是「陌生人只能发一条，等对方回复后才能再发」
-- ============================================================

CREATE TABLE IF NOT EXISTS `t_user_follow`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT UNSIGNED NOT NULL COMMENT '关注者',
    `target_id`   BIGINT UNSIGNED NOT NULL COMMENT '被关注者',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_follow` (`user_id`, `target_id`),
    KEY `idx_target` (`target_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='用户关注关系';

CREATE TABLE IF NOT EXISTS `t_social_message`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `from_id`     BIGINT UNSIGNED NOT NULL COMMENT '发送者',
    `to_id`       BIGINT UNSIGNED NOT NULL COMMENT '接收者',
    `content`     VARCHAR(500)    NOT NULL COMMENT '私信内容（图片消息存 URL）',
    `type`        VARCHAR(16)     NOT NULL DEFAULT 'TEXT' COMMENT '消息类型：TEXT / IMAGE',
    `read_flag`   TINYINT         NOT NULL DEFAULT 0 COMMENT '0 未读 / 1 已读',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_conv` (`from_id`, `to_id`, `id`),
    KEY `idx_to_read` (`to_id`, `read_flag`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='用户私信';

-- ============================================================
-- 一起听歌房间
-- 规则：
--   * 房主创建房间，拿到 6 位房间号，可邀请好友（互关）加入
--   * 房主负责换歌 / 播放暂停，并每 5 秒上报进度
--   * 成员进度 = position_sec + （playing 时）now - state_time
--   * 成员加入 / 离开写 t_listen_room_event，房间页轮询后提示「XXX 加入了房间」
-- ============================================================

CREATE TABLE IF NOT EXISTS `t_listen_room`
(
    `id`           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_no`      VARCHAR(8)      NOT NULL COMMENT '房间号（6 位数字，可分享）',
    `owner_id`     BIGINT UNSIGNED NOT NULL COMMENT '房主',
    `title`        VARCHAR(40)     NOT NULL COMMENT '房间标题',
    `song_id`      BIGINT UNSIGNED          DEFAULT NULL COMMENT '当前一起听的歌曲ID',
    `playing`      TINYINT         NOT NULL DEFAULT 0 COMMENT '1 播放中 / 0 暂停',
    `position_sec` INT             NOT NULL DEFAULT 0 COMMENT '上报进度（秒）',
    `state_time`   DATETIME                 DEFAULT NULL COMMENT '进度对应的时间点',
    `status`       VARCHAR(16)     NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/CLOSED',
    `member_limit` INT             NOT NULL DEFAULT 50 COMMENT '房间人数上限（房主可调，2~50）',
    `playlist_id` BIGINT UNSIGNED NULL COMMENT '绑定歌单ID（NULL 单曲模式）',
    `playlist_title` VARCHAR(64) NULL COMMENT '歌单名称',
    `playlist_song_ids` TEXT NULL COMMENT '歌单歌曲ID（逗号分隔）',
    `playlist_index` INT NOT NULL DEFAULT 0 COMMENT '当前播放序号',
    `create_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_room_no` (`room_no`),
    KEY `idx_owner_status` (`owner_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='一起听歌房间';

CREATE TABLE IF NOT EXISTS `t_listen_room_member`
(
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`          BIGINT UNSIGNED NOT NULL,
    `user_id`          BIGINT UNSIGNED NOT NULL,
    `join_time`        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `last_active_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近轮询时间（超时视为离开）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_room_user` (`room_id`, `user_id`),
    KEY `idx_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='一起听歌房间成员';

CREATE TABLE IF NOT EXISTS `t_listen_room_event`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `room_id`     BIGINT UNSIGNED NOT NULL,
    `user_id`     BIGINT UNSIGNED          DEFAULT NULL,
    `action`      VARCHAR(16)     NOT NULL COMMENT 'JOIN/LEAVE/SONG/INVITE/CLOSE',
    `detail`      VARCHAR(120)             DEFAULT NULL COMMENT '提示文案',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_room_id` (`room_id`, `id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='一起听歌房间事件';

-- ============================================================
-- SVC-06 交易支付：退款单（pay_refund）
-- 充值单退款：先扣回星币（余额不足不允许退），再调渠道原路退回；
-- mock 通道直接成功，微信/支付宝返回退款单号后置 SUCCESS。
-- ============================================================
CREATE TABLE IF NOT EXISTS `t_pay_refund`
(
    `id`                BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `refund_no`         VARCHAR(40)     NOT NULL COMMENT '退款单号',
    `order_no`          VARCHAR(40)     NOT NULL COMMENT '原充值单号',
    `user_id`           BIGINT UNSIGNED NOT NULL,
    `channel`           VARCHAR(16)     NOT NULL COMMENT 'ALIPAY / WXPAY / MOCK',
    `amount`            DECIMAL(10, 2)  NOT NULL COMMENT '退款金额（元）',
    `coins`             BIGINT UNSIGNED NOT NULL COMMENT '扣回的星币',
    `reason`            VARCHAR(200)             DEFAULT NULL COMMENT '退款原因',
    `status`            VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/SUCCESS/FAILED',
    `channel_refund_no` VARCHAR(64)              DEFAULT NULL COMMENT '渠道退款单号',
    `operator_id`       BIGINT UNSIGNED          DEFAULT NULL COMMENT '发起人（用户本人或管理员）',
    `admin_refund`      TINYINT         NOT NULL DEFAULT 0 COMMENT '1=管理员代退（忽略 7 天与余额校验）',
    `message`           VARCHAR(200)             DEFAULT NULL COMMENT '失败原因/渠道返回',
    `refund_time`       DATETIME                 DEFAULT NULL,
    `create_time`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_refund_no` (`refund_no`),
    KEY `idx_order_no` (`order_no`),
    KEY `idx_user_time` (`user_id`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='交易退款单（pay_refund）';

-- ============================================================
-- SVC-08 社交互动：私信会话表（soc_chat_session）
-- 每条记录代表「我 vs 某个人」的会话：最后一条消息、未读数、置顶、免打扰。
-- 发私信时双向 upsert；已读时清零未读。
-- ============================================================
CREATE TABLE IF NOT EXISTS `t_social_session`
(
    `id`              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `user_id`         BIGINT UNSIGNED NOT NULL COMMENT '会话归属人',
    `peer_id`         BIGINT UNSIGNED NOT NULL COMMENT '对话方',
    `last_message_id` BIGINT UNSIGNED          DEFAULT NULL,
    `last_content`    VARCHAR(120)             DEFAULT NULL COMMENT '最后一条消息摘要',
    `last_from_me`    TINYINT         NOT NULL DEFAULT 0 COMMENT '1=最后一条是我发的',
    `last_time`       DATETIME                 DEFAULT NULL,
    `unread`          INT             NOT NULL DEFAULT 0 COMMENT '未读数',
    `pinned`          TINYINT         NOT NULL DEFAULT 0 COMMENT '置顶',
    `muted`           TINYINT         NOT NULL DEFAULT 0 COMMENT '免打扰',
    `create_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_peer` (`user_id`, `peer_id`),
    KEY `idx_user_time` (`user_id`, `last_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='私信会话（soc_chat_session）';


-- 平台日统计快照（SRS ADM-01 平台数据看板）
CREATE TABLE IF NOT EXISTS `t_stat_daily`
(
    `id`               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `stat_date`        DATE            NOT NULL COMMENT '统计日期',
    `new_users`        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '新增用户',
    `active_users`     BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '活跃用户（当天有播放）',
    `play_count`       BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '播放次数',
    `recharge_amount`  DECIMAL(10, 2)  NOT NULL DEFAULT 0 COMMENT '星币充值收入（元）',
    `vip_amount`       DECIMAL(10, 2)  NOT NULL DEFAULT 0 COMMENT '会员订单收入（元）',
    `tip_coins`        BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '打赏总额（星币）',
    `purchase_count`   BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '收费单曲成交笔数',
    `create_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_stat_date` (`stat_date`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci COMMENT ='平台日统计快照';

CREATE TABLE IF NOT EXISTS `t_recharge_promotion`
(
    `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `name`        VARCHAR(64)     NOT NULL COMMENT '活动名称',
    `min_coins`   INT UNSIGNED    NOT NULL COMMENT '满足条件的最低充值星币数',
    `bonus_coins` INT UNSIGNED    NOT NULL COMMENT '赠送星币数',
    `start_time`  DATETIME        NULL COMMENT '开始时间（NULL 立即生效）',
    `end_time`    DATETIME        NULL COMMENT '结束时间（NULL 长期有效）',
    `enabled`     TINYINT         NOT NULL DEFAULT 1 COMMENT '0 停用 / 1 启用',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_enabled_min` (`enabled`, `min_coins`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='充值赠送活动';

CREATE TABLE IF NOT EXISTS `t_vip_plan`
(
    `id`          BIGINT UNSIGNED NOT NULL COMMENT '套餐ID',
    `name`        VARCHAR(64)     NOT NULL COMMENT '套餐名称',
    `tier`        VARCHAR(16)     NOT NULL DEFAULT 'VIP' COMMENT 'VIP / SVIP',
    `days`        INT UNSIGNED    NOT NULL COMMENT '有效天数',
    `months`      INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '按月粒度 1/3/6/12，0 按天',
    `price`       DECIMAL(10, 2)  NOT NULL COMMENT '现价',
    `badge`       VARCHAR(16)     NULL COMMENT '角标',
    `recommended` TINYINT         NOT NULL DEFAULT 0 COMMENT '是否推荐',
    `enabled`     TINYINT         NOT NULL DEFAULT 1 COMMENT '0 下架 / 1 在售',
    `sort`        INT             NOT NULL DEFAULT 0 COMMENT '排序',
    `description` VARCHAR(255)    NULL COMMENT '权益说明',
    `create_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time` DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='VIP 套餐';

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
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT ='VIP 亲密关系共享';