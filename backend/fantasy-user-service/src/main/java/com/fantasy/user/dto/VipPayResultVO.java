package com.fantasy.user.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 模拟支付结果
 */
@Data
public class VipPayResultVO implements Serializable {

    private Long orderId;

    private String orderNo;

    /** PAID */
    private String status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime payTime;

    /** 支付后的最新 VIP 状态 */
    private VipStatusVO vip;
}
