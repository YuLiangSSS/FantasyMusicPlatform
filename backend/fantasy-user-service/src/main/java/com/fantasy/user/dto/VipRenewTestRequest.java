package com.fantasy.user.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 内测免费续费请求（仅 TESTER）
 */
@Data
public class VipRenewTestRequest {

    @NotNull(message = "请输入续费天数")
    private Integer days;
}
