package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.user.dto.EmailCodeResult;
import com.fantasy.user.dto.EmailLoginRequest;
import com.fantasy.user.dto.EmailRegisterRequest;
import com.fantasy.user.dto.ForgotPasswordRequest;
import com.fantasy.user.dto.LoginRequest;
import com.fantasy.user.dto.LoginResponse;
import com.fantasy.user.dto.RegisterRequest;
import com.fantasy.user.dto.SendEmailCodeRequest;
import com.fantasy.user.dto.SendSmsCodeRequest;
import com.fantasy.user.dto.SmsCodeResult;
import com.fantasy.user.dto.SmsLoginRequest;
import com.fantasy.user.dto.SmsRegisterRequest;
import com.fantasy.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口：注册 / 登录 / 登出 / 找回密码
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;

    @PostMapping("/register")
    public Result<LoginResponse> register(@Valid @RequestBody RegisterRequest request) {
        return Result.success("注册成功", userService.register(request));
    }

    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return Result.success("登录成功", userService.login(request));
    }

    @PostMapping("/logout")
    public Result<Void> logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        userService.logout(authorization);
        return Result.success();
    }

    @PostMapping("/password/forgot")
    public Result<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        userService.resetPassword(request);
        return Result.success("密码已重置，请使用新密码登录", null);
    }

    /** 发送登录/注册短信验证码（5 分钟有效） */
    @PostMapping("/sms/send")
    public Result<SmsCodeResult> sendSmsCode(@Valid @RequestBody SendSmsCodeRequest request) {
        return Result.success("验证码已发送", userService.sendSmsCode(request));
    }

    /** 手机号 + 短信验证码登录；手机号未注册时自动创建账号 */
    @PostMapping("/sms/login")
    public Result<LoginResponse> smsLogin(@Valid @RequestBody SmsLoginRequest request) {
        return Result.success("登录成功", userService.smsLogin(request));
    }

    /** 手机号 + 短信验证码注册 */
    @PostMapping("/sms/register")
    public Result<LoginResponse> smsRegister(@Valid @RequestBody SmsRegisterRequest request) {
        return Result.success("注册成功", userService.smsRegister(request));
    }

    /** 发送登录/注册邮箱验证码（5 分钟有效） */
    @PostMapping("/email/send")
    public Result<EmailCodeResult> sendEmailCode(@Valid @RequestBody SendEmailCodeRequest request) {
        return Result.success("验证码已发送", userService.sendEmailCode(request));
    }

    /** 邮箱 + 验证码登录；邮箱未注册时自动创建账号 */
    @PostMapping("/email/login")
    public Result<LoginResponse> emailLogin(@Valid @RequestBody EmailLoginRequest request) {
        return Result.success("登录成功", userService.emailLogin(request));
    }

    /** 邮箱 + 验证码注册 */
    @PostMapping("/email/register")
    public Result<LoginResponse> emailRegister(@Valid @RequestBody EmailRegisterRequest request) {
        return Result.success("注册成功", userService.emailRegister(request));
    }
}
