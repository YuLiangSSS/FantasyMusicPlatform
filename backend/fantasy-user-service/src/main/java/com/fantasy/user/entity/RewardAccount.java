package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户签到收益账户（MySQL：t_reward_account，SRS 2.12）。
 *
 * <p>与星币钱包（t_wallet）完全分离：签到奖励只进这里，提现也只能从这里扣，
 * 充值来的星币只能用于消费（开通 VIP / 打赏 / 购买单曲等），不能直接提现。</p>
 */
@Data
@TableName("t_reward_account")
public class RewardAccount implements Serializable {

    /** 与用户一对一 */
    @TableId(type = IdType.INPUT)
    private Long userId;

    /** 签到收益余额（星币） */
    private Long balance;

    /** 累计获得（星币） */
    private Long totalEarned;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
