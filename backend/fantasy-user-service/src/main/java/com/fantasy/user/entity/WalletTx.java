package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 星币流水 */
@Data
@TableName("t_wallet_tx")
public class WalletTx implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** RECHARGE / SPEND / WITHDRAW / REFUND */
    private String changeType;

    /** 变动星币数：正数入账，负数出账 */
    private Long coins;

    private Long balanceAfter;

    private String bizNo;

    private String remark;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
