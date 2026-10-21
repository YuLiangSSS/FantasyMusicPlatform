package com.fantasy.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 找回密码：校验账号与绑定邮箱一致后重置。
 * <p>学生项目不接入短信/邮件服务，采用「账号 + 绑定邮箱」双重校验。</p>
 */
@Data
public class ForgotPasswordRequest {

    @NotBlank(message = "请输入用户名 / 邮箱")
    private String account;

    @NotBlank(message = "请输入账号绑定的邮箱")
    @Email(message = "邮箱格式不正确")
    private String email;

    @NotBlank(message = "请输入新密码")
    @Size(min = 6, max = 32, message = "新密码长度为 6-32 位")
    private String newPassword;
}
