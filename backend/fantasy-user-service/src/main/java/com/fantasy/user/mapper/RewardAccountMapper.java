package com.fantasy.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.user.entity.RewardAccount;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/** 签到收益账户（SRS 2.12，与星币钱包分离） */
@Mapper
public interface RewardAccountMapper extends BaseMapper<RewardAccount> {

    /** 首次访问自动建账户 */
    @Insert("INSERT IGNORE INTO t_reward_account(user_id, balance, total_earned) VALUES(#{userId}, 0, 0)")
    int init(@Param("userId") Long userId);

    /** 原子加减余额；提现时 delta 为负，余额不足时影响 0 行 */
    @Update("UPDATE t_reward_account SET balance = balance + #{delta}, "
            + "total_earned = total_earned + CASE WHEN #{delta} > 0 THEN #{delta} ELSE 0 END "
            + "WHERE user_id = #{userId} AND balance + #{delta} >= 0")
    int addBalance(@Param("userId") Long userId, @Param("delta") long delta);
}
