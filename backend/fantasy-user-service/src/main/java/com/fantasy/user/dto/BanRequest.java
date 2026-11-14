package com.fantasy.user.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员封禁用户请求
 */
@Data
public class BanRequest {

    @NotNull(message = "用户ID不能为空")
    private Long userId;

    /** 封禁天数：0 表示永久封禁 */
    @Min(value = 0, message = "封禁天数不能为负数")
    private Integer days;

    @NotBlank(message = "封禁原因不能为空")
    @Size(min = 10, max = 200, message = "封禁原因需填写 10~200 字")
    private String reason;
}
