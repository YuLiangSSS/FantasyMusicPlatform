package com.fantasy.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 找回密码：账号 + 绑定邮箱 + 邮箱验证码三重校验后重置密码。
 *
 * <p>验证码由 {@code POST /api/auth/email/send}（scene=RESET）发送到绑定邮箱，
 * 5 分钟有效、60 秒重发冷却、错 5 次失效。没有验证码就无法改密——
 * 早期版本只比对「账号 + 邮箱」字符串就能重置任意账号（含管理员），属于账号接管漏洞。</p>
 */
@Data
public class ForgotPasswordRequest {

    @NotBlank(message = "请输入用户名 / 邮箱")
    @Size(max = 100, message = "账号过长")
    private String account;

    @NotBlank(message = "请输入账号绑定的邮箱")
    @Email(message = "邮箱格式不正确")
    @Size(max = 100, message = "邮箱过长")
    private String email;

    /** 发送到绑定邮箱的 6 位验证码 */
    @NotBlank(message = "请输入邮箱验证码")
    @Pattern(regexp = "^\\d{6}$", message = "验证码为 6 位数字")
    private String code;

    @NotBlank(message = "请输入新密码")
    @Size(min = 6, max = 32, message = "新密码长度为 6-32 位")
    private String newPassword;
}
