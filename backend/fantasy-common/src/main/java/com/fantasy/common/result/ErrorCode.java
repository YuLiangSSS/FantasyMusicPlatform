package com.fantasy.common.result;

import lombok.Getter;

/**
 * 业务错误码
 */
@Getter
public enum ErrorCode {

    UNAUTHORIZED(401, "登录状态已失效，请重新登录"),
    FORBIDDEN(403, "没有权限执行该操作"),
    NOT_FOUND(404, "资源不存在"),
    BAD_REQUEST(400, "请求参数有误"),
    CONFLICT(409, "数据冲突"),
    SERVER_ERROR(500, "服务器开小差了，请稍后再试"),

    // 用户模块
    USERNAME_EXISTS(1001, "用户名已被注册"),
    EMAIL_EXISTS(1002, "邮箱已被注册"),
    PHONE_EXISTS(1003, "手机号已被注册"),
    USER_NOT_FOUND(1004, "用户不存在"),
    PASSWORD_ERROR(1005, "账号或密码不正确"),
    ACCOUNT_DISABLED(1006, "账号已被封禁"),
    OLD_PASSWORD_ERROR(1007, "原密码不正确"),
    EMAIL_NOT_MATCH(1008, "邮箱与账号不匹配"),
    FILE_TYPE_NOT_ALLOWED(1009, "仅支持 jpg/png/webp/gif 格式的图片"),
    FILE_TOO_LARGE(1010, "图片大小不能超过 5MB"),
    VERIFY_CODE_INVALID(1011, "验证码不正确"),
    VERIFY_CODE_EXPIRED(1012, "验证码已过期，请重新获取"),
    VERIFY_CODE_TOO_FREQUENT(1013, "验证码发送过于频繁，请稍后再试"),
    VERIFY_CODE_TOO_MANY_ATTEMPTS(1014, "验证码错误次数过多，请重新获取"),
    CONTACT_NOT_CHANGED(1015, "新账号与当前绑定账号相同"),
    CONTACT_CHANNEL_UNSUPPORTED(1016, "暂不支持该绑定类型"),
    SMS_CODE_INVALID(1017, "验证码不正确"),
    SMS_CODE_EXPIRED(1018, "验证码已过期，请重新获取"),
    SMS_TOO_FREQUENT(1019, "验证码发送过于频繁，请稍后再试"),
    SMS_TOO_MANY_ATTEMPTS(1020, "验证码错误次数过多，请重新获取"),
    SMS_SEND_FAILED(1021, "短信发送失败，请稍后再试"),
    SMS_PHONE_INVALID(1022, "手机号格式不正确"),
    EMAIL_CODE_INVALID(1023, "验证码不正确"),
    EMAIL_CODE_EXPIRED(1024, "验证码已过期，请重新获取"),
    EMAIL_TOO_FREQUENT(1025, "验证码发送过于频繁，请稍后再试"),
    EMAIL_TOO_MANY_ATTEMPTS(1026, "验证码错误次数过多，请重新获取"),
    EMAIL_SEND_FAILED(1027, "邮件发送失败，请稍后再试"),

    // 申诉模块
    APPEAL_NOT_BANNED(1028, "当前账号未被封禁，无需申诉"),
    APPEAL_REASON_INVALID(1029, "申诉理由需在 10-500 字之间"),
    APPEAL_PENDING_EXISTS(1030, "已有一条待处理的申诉，请等待审核"),
    APPEAL_NOT_FOUND(1031, "申诉记录不存在"),
    APPEAL_ALREADY_HANDLED(1032, "该申诉已处理，不可重复操作"),
    APPEAL_TARGET_NOT_BANNED(1033, "目标账号未被封禁"),

    // 音乐模块
    SONG_NOT_FOUND(2001, "歌曲不存在"),
    ARTIST_NOT_FOUND(2002, "歌手不存在"),
    ALBUM_NOT_FOUND(2003, "专辑不存在"),
    // 曲库后台维护（SVC-02）
    SONG_STATUS_INVALID(2004, "歌曲当前状态不允许该操作"),
    SONG_NOT_APPROVED(2005, "歌曲未通过审核，不能发布"),
    CATEGORY_NOT_FOUND(2006, "曲风分类不存在"),
    CATEGORY_HAS_CHILDREN(2007, "该分类下还有子分类，不能删除"),
    CATEGORY_NAME_DUPLICATE(2008, "同级下已存在同名分类"),
    SINGER_NAME_DUPLICATE(2009, "已存在同名歌手"),

    // 曲库模块
    PLAYLIST_NOT_FOUND(3001, "歌单不存在"),
    PLAYLIST_NOT_OWNER(3002, "只能操作自己创建的歌单"),
    SONG_ALREADY_IN_PLAYLIST(3003, "歌曲已在歌单中"),
    PLAYLIST_LIMIT(3004, "歌单数量已达上限"),
    PLAYLIST_SONG_LIMIT(3005, "单个歌单最多添加 500 首歌曲");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
