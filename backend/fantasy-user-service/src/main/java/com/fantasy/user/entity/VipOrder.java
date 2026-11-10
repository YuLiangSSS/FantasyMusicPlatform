package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * VIP 订单实体（MySQL：t_vip_order）
 */
@Data
@TableName("t_vip_order")
public class VipOrder implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号（全局唯一） */
    private String orderNo;

    private Long userId;

    private Long planId;

    private String planName;

    /** 套餐等级：VIP（普通）/ SVIP（超级） */
    private String tier;

    /** 套餐天数 */
    private Integer days;

    /** 下单时套餐价格快照 */
    private BigDecimal price;

    /** PENDING / PAID / CANCELLED */
    private String status;

    /** 支付方式：MOCK（模拟）/ ALIPAY（支付宝沙箱）/ WXPAY（微信支付） */
    private String payMethod;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    private LocalDateTime payTime;

    /** 第三方交易号（支付宝 trade_no / 微信 transaction_id），用于对账与幂等 */
    private String tradeNo;
}
