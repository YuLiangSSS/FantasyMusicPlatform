package com.fantasy.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 获取换绑验证码
 */
@Data
public class SendVerifyCodeRequest {

    /** EMAIL / PHONE */
    @NotBlank(message = "请选择绑定类型")
    private String channel;

    /** 待绑定的新邮箱或新手机号 */
    @NotBlank(message = "请输入新的邮箱或手机号")
    @Size(max = 100, message = "账号长度过长")
    private String target;
}
