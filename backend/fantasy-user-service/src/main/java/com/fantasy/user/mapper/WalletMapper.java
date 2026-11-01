package com.fantasy.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.user.entity.Wallet;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface WalletMapper extends BaseMapper<Wallet> {

    /** 首次访问时初始化钱包（并发安全） */
    @Insert("INSERT IGNORE INTO t_wallet(user_id, balance) VALUES(#{userId}, 0)")
    int ensureWallet(@Param("userId") Long userId);

    /**
     * 原子加/减余额：delta 为负时，余额不足会不匹配 WHERE（返回 0），
     * 避免“先查再改”在并发下把余额扣成负数。
     */
    @Update("UPDATE t_wallet SET balance = balance + #{delta} " +
            "WHERE user_id = #{userId} AND balance + #{delta} >= 0")
    int addBalance(@Param("userId") Long userId, @Param("delta") long delta);
}
