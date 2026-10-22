package com.fantasy.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 换绑手机号 / 邮箱
 */
@Data
public class BindContactRequest {

    /** EMAIL / PHONE */
    @NotBlank(message = "请选择绑定类型")
    private String channel;

    @NotBlank(message = "请输入新的邮箱或手机号")
    @Size(max = 100, message = "账号长度过长")
    private String target;

    @NotBlank(message = "请输入验证码")
    @Pattern(regexp = "^\\d{6}$", message = "验证码为 6 位数字")
    private String code;
}
