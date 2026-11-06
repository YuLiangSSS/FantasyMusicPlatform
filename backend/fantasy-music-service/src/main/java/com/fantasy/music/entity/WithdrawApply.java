package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 歌手收益提现申请（MySQL：t_withdraw_apply，SRS SET-02 收益提现）。
 *
 * <p>只允许按固定三档申请：1000 / 5000 / 10000 星币，分别折算 7 / 40 / 90 元；
 * 且只能用「已结算」收益申请（PENDING 状态占额度，后台打款后转 PAID，驳回转 REJECTED 并释放额度）。</p>
 */
@Data
@TableName("t_withdraw_apply")
public class WithdrawApply {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 申请用户（歌手账号） */
    private Long userId;

    /** 收益归属歌手 */
    private Long singerId;

    /** 提现星币数（1000 / 5000 / 10000） */
    private Long coins;

    /** 折算人民币金额（元） */
    private Long amountYuan;

    /** PENDING / PAID / REJECTED */
    private String status;

    /** 收款渠道：ALIPAY / WXPAY / BANK */
    private String channel;

    /** 申请时的收款账户快照 */
    private String account;

    /** 处理备注 */
    private String note;

    /** 处理人（管理员） */
    private Long operatorId;

    private LocalDateTime handleTime;

    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填 */
    private LocalDateTime createTime;
}
