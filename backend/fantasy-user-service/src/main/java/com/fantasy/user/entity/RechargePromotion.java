package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 充值赠送活动（SRS VIP-01） */
@Data
@TableName("t_recharge_promotion")
public class RechargePromotion implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    /** 满足条件的最低充值星币数 */
    private Integer minCoins;

    /** 赠送星币数 */
    private Integer bonusCoins;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private Integer enabled;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
