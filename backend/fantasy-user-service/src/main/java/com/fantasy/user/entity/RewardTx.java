package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 签到收益流水（MySQL：t_reward_tx，SRS 2.12） */
@Data
@TableName("t_reward_tx")
public class RewardTx implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** SIGNIN 签到入账 / WITHDRAW 提现扣减 */
    private String type;

    /** 变动星币数（入账为正、提现为负） */
    private Long coins;

    private Long balanceAfter;

    private String bizNo;

    private String remark;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
