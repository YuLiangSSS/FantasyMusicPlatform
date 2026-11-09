package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 交易退款单（SVC-06 pay_refund）。
 *
 * <p>一次退款对应一条记录：先把星币扣回，再调渠道原路退回；
 * 渠道返回成功才置 SUCCESS，渠道报错则把星币还回去并置 FAILED。</p>
 */
@Data
@TableName("t_pay_refund")
public class PayRefund implements Serializable {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    @TableId(type = IdType.AUTO)
    private Long id;

    private String refundNo;

    private String orderNo;

    private Long userId;

    /** ALIPAY / WXPAY / MOCK */
    private String channel;

    private BigDecimal amount;

    private Long coins;

    private String reason;

    private String status;

    private String channelRefundNo;

    private Long operatorId;

    /** 1 = 管理员代退 */
    private Integer adminRefund;

    private String message;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime refundTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
}
