package com.fantasy.user.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 短信验证码下发结果
 */
@Data
@AllArgsConstructor
public class SmsCodeResult {

    /** 脱敏手机号，如 138****0000 */
    private String phone;

    /** 验证码有效期（秒） */
    private int expireSeconds;

    /** 多少秒后可以重新获取 */
    private int resendAfter;

    /** 测试号码 / 模拟模式下回显验证码，真实发送时为 null */
    private String devCode;
}
