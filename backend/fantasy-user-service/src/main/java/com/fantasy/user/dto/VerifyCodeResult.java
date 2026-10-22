package com.fantasy.user.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 验证码下发结果
 */
@Data
@AllArgsConstructor
public class VerifyCodeResult {

    private String channel;

    /** 脱敏后的接收地址，如 138****8000 / ab***@qq.com */
    private String target;

    /** 有效期（秒） */
    private int expireSeconds;

    /** 多少秒后可以重新获取 */
    private int resendAfter;

    /** 本地演示环境直接回显验证码；生产环境（短信/邮件真实下发）返回 null */
    private String devCode;
}
