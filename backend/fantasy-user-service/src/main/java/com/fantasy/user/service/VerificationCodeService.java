package com.fantasy.user.service;

import com.fantasy.user.constant.VerifyChannel;
import com.fantasy.user.dto.VerifyCodeResult;

/**
 * 换绑手机号 / 邮箱的验证码服务
 */
public interface VerificationCodeService {

    /** 生成验证码并“下发”（本地演示环境直接回显，生产环境替换为短信/邮件服务） */
    VerifyCodeResult send(Long userId, VerifyChannel channel, String target);

    /** 校验验证码；校验通过后立即失效，失败累计次数（最多 5 次） */
    void verify(Long userId, VerifyChannel channel, String target, String code);
}
