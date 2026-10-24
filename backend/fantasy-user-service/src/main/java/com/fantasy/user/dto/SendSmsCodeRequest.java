package com.fantasy.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 发送短信验证码
 */
@Data
public class SendSmsCodeRequest {

    @NotBlank(message = "请输入手机号")
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    /** LOGIN 登录 / REGISTER 注册，默认 LOGIN */
    @Pattern(regexp = "^(LOGIN|REGISTER)$", message = "场景参数不正确")
    private String scene = "LOGIN";
}
