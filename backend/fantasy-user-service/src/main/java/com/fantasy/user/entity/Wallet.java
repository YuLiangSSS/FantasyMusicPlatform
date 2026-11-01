package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 星币钱包（一人一行，只存余额；所有变动都记 t_wallet_tx） */
@Data
@TableName("t_wallet")
public class Wallet implements Serializable {

    @TableId
    private Long userId;

    /** 星币余额（1 元 = 100 星币） */
    private Long balance;

    private LocalDateTime updateTime;
}
