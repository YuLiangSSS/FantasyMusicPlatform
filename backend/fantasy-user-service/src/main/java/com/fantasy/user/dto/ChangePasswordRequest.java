package com.fantasy.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改 / 设置登录密码。
 *
 * <p>短信、邮箱验证码登录自动建号的账号从没设置过密码（{@code t_user.password_set = 0}），
 * 这类账号第一次设置密码不需要原密码，{@code oldPassword} 可以为空；
 * 已经设置过密码的账号仍然必须校验原密码。</p>
 *
 * <p>SRS ACC-04：新密码 8~20 位，必须同时包含字母和数字；且不能与原密码相同（服务层校验）。</p>
 */
@Data
public class ChangePasswordRequest {

    /** 原密码：仅「已设置过密码」的账号必填 */
    @Size(max = 32, message = "原密码长度不合法")
    private String oldPassword;

    @NotBlank(message = "请输入新密码")
    @Size(min = 8, max = 20, message = "新密码长度为 8-20 位")
    @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "新密码必须同时包含字母和数字")
    private String newPassword;
}
