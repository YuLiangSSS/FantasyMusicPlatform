package com.fantasy.user.service;

import com.fantasy.user.dto.EmailCodeResult;

/**
 * 登录/注册邮箱验证码
 */
public interface EmailCodeService {

    /** 生成并发送 6 位验证码，5 分钟有效、60 秒内不可重复获取 */
    EmailCodeResult send(String email, String sceneLabel);

    /** 校验验证码；通过后立即失效，失败累计次数（最多 5 次） */
    void verify(String email, String code);
}
