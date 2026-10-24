package com.fantasy.user.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 创建 VIP 订单请求
 */
@Data
public class VipOrderCreateRequest {

    @NotNull(message = "请选择要开通的 VIP 套餐")
    private Long planId;
}
