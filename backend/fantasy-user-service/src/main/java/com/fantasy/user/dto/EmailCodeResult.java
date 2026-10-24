package com.fantasy.user.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 邮箱验证码下发结果
 */
@Data
@AllArgsConstructor
public class EmailCodeResult {

    /** 脱敏邮箱，如 te***@fantasy.fm */
    private String email;

    /** 验证码有效期（秒） */
    private int expireSeconds;

    /** 多少秒后可以重新获取 */
    private int resendAfter;

    /** 测试邮箱 / 模拟模式下回显验证码，真实发送时为 null */
    private String devCode;
}
