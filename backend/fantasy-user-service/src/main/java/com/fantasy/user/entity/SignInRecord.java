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
 * 每日签到记录（SVC-11：每日签到与代币奖励发放，每用户每天一条）
 */
@Data
@TableName("t_sign_in_record")
public class SignInRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 签到日期 */
    private LocalDate signDate;

    /** 本次奖励星币数 */
    private Long rewardCoins;

    /** 截至当天的连续签到天数 */
    private Integer continuousDays;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
