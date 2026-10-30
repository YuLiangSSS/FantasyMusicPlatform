package com.fantasy.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 发送邮箱验证码
 */
@Data
public class SendEmailCodeRequest {

    @NotBlank(message = "请输入邮箱")
    @Email(message = "邮箱格式不正确")
    @Size(max = 100, message = "邮箱过长")
    private String email;

    /** LOGIN 登录 / REGISTER 注册 / RESET 找回密码，默认 LOGIN */
    @Pattern(regexp = "^(LOGIN|REGISTER|RESET)$", message = "场景参数不正确")
    private String scene = "LOGIN";
}
