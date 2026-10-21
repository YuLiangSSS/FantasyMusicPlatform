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

    // 音乐模块
    SONG_NOT_FOUND(2001, "歌曲不存在"),
    ARTIST_NOT_FOUND(2002, "歌手不存在"),
    ALBUM_NOT_FOUND(2003, "专辑不存在"),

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
