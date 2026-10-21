package com.fantasy.user.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginRequest {

    @NotBlank(message = "请输入用户名 / 邮箱 / 手机号")
    private String account;

    @NotBlank(message = "请输入密码")
    private String password;
}
