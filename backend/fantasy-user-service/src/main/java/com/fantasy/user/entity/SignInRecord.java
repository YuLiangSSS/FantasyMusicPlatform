package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 每日签到记录（SRS 2.12 UC-MSG-02：每日签到与代币奖励发放，每用户每天一条）
 */
@Data
@TableName("t_sign_in_record")
public class SignInRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 签到日期 */
    private LocalDate signDate;

    /** 本次奖励星币数（基础奖励 + 连续签到里程碑奖励） */
    private Long rewardCoins;

    /** 截至当天的连续签到天数 */
    private Integer continuousDays;

    /** 签到来源 IP（风控留痕，取自网关透传的 X-Forwarded-For / X-Real-IP） */
    private String signIp;

    /** 奖励对应的星币流水号（t_wallet_tx.biz_no），本日无奖励时为 null */
    private String rewardTransNo;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
