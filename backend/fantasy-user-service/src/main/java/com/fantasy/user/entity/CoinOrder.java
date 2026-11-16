package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 星币充值 / 提现订单 */
@Data
@TableName("t_coin_order")
public class CoinOrder implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** COIN 前缀=充值，WD 前缀=提现 */
    private String orderNo;

    private Long userId;

    /** RECHARGE / WITHDRAW */
    private String type;

    /** 资金来源：WALLET 星币钱包 / REWARD 签到收益（提现单） */
    private String accountType;

    private Long coins;

    /** 元，1 元 = 100 星币 */
    private BigDecimal amount;

    /** PENDING / PAID / CANCELLED */
    private String status;

    /** ALIPAY / WXPAY / MOCK */
    private String channel;

    private String tradeNo;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime payTime;
}
