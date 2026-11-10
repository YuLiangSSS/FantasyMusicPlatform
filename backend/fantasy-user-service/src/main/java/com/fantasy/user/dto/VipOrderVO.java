package com.fantasy.user.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * VIP 订单（下单 / 最近订单列表）
 */
@Data
public class VipOrderVO implements Serializable {

    private Long id;

    private String orderNo;

    private Long planId;

    private String planName;

    /** VIP（普通）/ SVIP（超级） */
    private String tier;

    private Integer days;

    private BigDecimal price;

    /** PENDING / PAID / CANCELLED */
    private String status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
