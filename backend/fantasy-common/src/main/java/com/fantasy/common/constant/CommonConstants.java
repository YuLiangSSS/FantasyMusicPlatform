package com.fantasy.common.constant;

/**
 * 通用常量
 */
public final class CommonConstants {

    private CommonConstants() {
    }

    /** 网关向下游透传的用户信息请求头 */
    public static final String HEADER_USER_ID = "X-User-Id";
    public static final String HEADER_USERNAME = "X-Username";
    public static final String HEADER_ROLE = "X-User-Role";
    /** 身份头签名的时间戳与 HMAC 值：下游只接受签名有效的身份头，直连业务端口无法冒充 */
    public static final String HEADER_USER_TS = "X-User-Ts";
    public static final String HEADER_USER_SIGN = "X-User-Sign";

    /** 服务间内部调用校验头（跨服务写入消息通知等，禁止外部伪造） */
    public static final String HEADER_INTERNAL_KEY = "X-Internal-Key";

    public static final String ROLE_USER = "USER";
    /** 歌手（音乐人）：本质是用户，多一个音乐人身份，可进入创作者中心 */
    public static final String ROLE_ARTIST = "ARTIST";
    public static final String ROLE_ADMIN = "ADMIN";

    /** 用户状态 */
    public static final String STATUS_NORMAL = "NORMAL";
    public static final String STATUS_BANNED = "BANNED";
    public static final String STATUS_PERMANENT_BANNED = "PERMANENT_BANNED";
}
