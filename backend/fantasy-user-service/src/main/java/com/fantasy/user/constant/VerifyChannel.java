package com.fantasy.user.constant;

import java.util.Locale;

/**
 * 验证码下发渠道：换绑邮箱 / 换绑手机号
 */
public enum VerifyChannel {

    EMAIL("邮箱"),
    PHONE("手机号");

    private final String label;

    VerifyChannel(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** 宽松解析：大小写不敏感，不认识的值返回 null（由调用方抛出业务异常） */
    public static VerifyChannel parse(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return VerifyChannel.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
