package com.fantasy.common.constant;

/**
 * Redis Key 统一规划
 * <p>音乐信息全部存放在 Redis 中（用户数据、歌单等关系型数据放在 MySQL）</p>
 */
public final class RedisKeys {

    private RedisKeys() {
    }

    public static final String PREFIX = "fantasy:";

    public static String song(Long id) {
        return PREFIX + "music:song:" + id;
    }

    public static final String SONG_IDS = PREFIX + "music:songs";

    public static String artist(Long id) {
        return PREFIX + "music:artist:" + id;
    }

    public static final String ARTIST_IDS = PREFIX + "music:artists";

    public static String album(Long id) {
        return PREFIX + "music:album:" + id;
    }

    public static final String ALBUM_IDS = PREFIX + "music:albums";

    public static String lyric(Long id) {
        return PREFIX + "music:lyric:" + id;
    }

    public static String genre(String genre) {
        return PREFIX + "music:genre:" + genre;
    }

    public static final String GENRES = PREFIX + "music:genres";

    /** 标签索引：tag -> 歌曲ID集合（SVC-02 按标签检索用，避免全量扫歌） */
    public static String tag(String tag) {
        return PREFIX + "music:tag:" + tag;
    }

    /** 全部标签名集合（用于发布/下架时清理旧标签索引） */
    public static final String TAGS = PREFIX + "music:tags";

    /** 播放量排行 ZSet */
    public static final String RANK_PLAY = PREFIX + "music:rank:play";

    /** 新歌排行 ZSet（按发行时间） */
    public static final String RANK_NEW = PREFIX + "music:rank:new";

    public static final String HOT_KEYWORDS = PREFIX + "music:hot:keywords";

    public static final String SEED_FLAG = PREFIX + "music:seeded";

    /** 网关登出黑名单：jti */
    public static String tokenBlacklist(String jti) {
        return PREFIX + "auth:blacklist:" + jti;
    }

    /** 登录失败计数：account（连续失败达阈值触发锁定） */
    public static String loginFail(String account) {
        return PREFIX + "auth:login:fail:" + account;
    }

    /** 登录锁定标记：account（锁定期内拒绝登录，值为解锁提示） */
    public static String loginLock(String account) {
        return PREFIX + "auth:login:lock:" + account;
    }

    /**
     * 用户当前令牌版本号（改密/重置密码后与库同步）。
     * <p>网关比对 JWT 中的 tv 声明与此值：token 版本落后即判定失效（强制下线）。</p>
     */
    public static String tokenVersion(Long userId) {
        return PREFIX + "auth:tokenver:" + userId;
    }

    /** 每日试听次数计数：userId:date（SRS PLAY-03 每日 5 次上限） */
    public static String previewQuota(Long userId, String date) {
        return PREFIX + "music:preview:quota:" + userId + ":" + date;
    }

    /** 试听凭证：token -> userId:songId（短时有效） */
    public static String previewTicket(String ticket) {
        return PREFIX + "music:preview:ticket:" + ticket;
    }

    /** 换绑手机号/邮箱验证码：channel:target */
    public static String verifyCode(String channel, String target) {
        return PREFIX + "user:verify:code:" + channel + ":" + target;
    }

    /** 验证码错误次数：channel:target */
    public static String verifyAttempts(String channel, String target) {
        return PREFIX + "user:verify:attempts:" + channel + ":" + target;
    }

    /** 验证码发送冷却（60 秒内不可重复获取）：userId:channel */
    public static String verifyCooldown(Long userId, String channel) {
        return PREFIX + "user:verify:cooldown:" + userId + ":" + channel;
    }

    /** 短信登录/注册验证码：phone（5 分钟有效） */
    public static String smsCode(String phone) {
        return PREFIX + "auth:sms:code:" + phone;
    }

    /** 短信验证码错误次数：phone */
    public static String smsAttempts(String phone) {
        return PREFIX + "auth:sms:attempts:" + phone;
    }

    /** 短信验证码发送冷却：phone */
    public static String smsCooldown(String phone) {
        return PREFIX + "auth:sms:cooldown:" + phone;
    }

    /** 邮箱登录/注册验证码：email（5 分钟有效） */
    public static String emailCode(String email) {
        return PREFIX + "auth:email:code:" + email;
    }

    /** 邮箱验证码错误次数：email */
    public static String emailAttempts(String email) {
        return PREFIX + "auth:email:attempts:" + email;
    }

    /** 邮箱验证码发送冷却：email */
    public static String emailCooldown(String email) {
        return PREFIX + "auth:email:cooldown:" + email;
    }

    /** 「猜你喜欢」推荐结果缓存（1 小时） */
    public static String recommendGuessLike(Long userId) {
        return PREFIX + "library:recommend:guess:" + userId;
    }

    /**
     * 被封禁用户（ZSET：member=userId，score=解封时间戳秒）。
     * <p>网关每次请求按 score 与当前时间比较判断是否仍封禁，所以「临时封禁到期」不需要任何定时任务，
     * 也不会出现集合成员永不过期导致用户被永久 403 的问题；永久封禁写入 {@link #PERMANENT_BAN_SCORE}。</p>
     */
    public static final String BANNED_USERS = PREFIX + "user:banned";

    /** 永久封禁的 score（2100-01-01 00:00:00 UTC） */
    public static final long PERMANENT_BAN_SCORE = 4102444800L;

    /** 单个用户的封禁详情（reason / banTime / days / expireTime），供封禁提示页展示 */
    public static String banInfo(Long userId) {
        return PREFIX + "user:ban:info:" + userId;
    }

    /** 管理员ID集合缓存（提交申诉时批量生成待办通知；5 分钟过期，封禁/解封/申诉提交会刷新） */
    public static final String ADMIN_IDS = PREFIX + "user:admin:ids";
    // ---------------------------------------------------------------- 播放防刷（SRS BR-15）

    /** 同一用户同一首歌的播放去重标记（5 分钟内重复上报不重复计播放量） */
    public static String playDedup(Long userId, Long songId) {
        return PREFIX + "music:play:dedup:" + userId + ":" + songId;
    }

    /** 用户每分钟播放上报计数（超过阈值视为异常频次） */
    public static String playRate(Long userId) {
        return PREFIX + "music:play:rate:" + userId;
    }

    /**
     * 创作者看板每日播放计数（SRS CRE-01）：按歌手 + 日期累加，用于 7/30/90 天趋势。
     * <p>只统计通过防刷去重的有效播放，保留 120 天。</p>
     */
    public static String creatorPlayDay(Long singerId, String date) {
        return PREFIX + "music:creator:plays:" + singerId + ":" + date;
    }

    /** 异常频次用户集合（score=最近一次触发时间戳），供后台/风控排查 */
    public static final String RISK_USERS = PREFIX + "music:risk:users";

    // ---------------------------------------------------------------- 歌单播放防刷（SVC-04）

    /** 同一用户对同一歌单的播放去重标记（5 分钟内重复调 play 不重复加 play_count） */
    public static String playlistPlayDedup(Long userId, Long playlistId) {
        return PREFIX + "library:playlist:play:dedup:" + userId + ":" + playlistId;
    }
}