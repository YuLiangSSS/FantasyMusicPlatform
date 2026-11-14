package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 歌手收益账单（MySQL：t_singer_income，SRS SET-03 收益分成结算）。
 *
 * <p>收入来源：TIP 打赏、PURCHASE 收费单曲分成、MEMBERSHIP 会员收听平分、AD 广告分成
 * （比例见 {@code t_share_rule}，SRS SET-03）。
 * 状态流转：PENDING（待结算）→ SETTLED（已结算，可提现）→ WITHDRAWN（已提现）。</p>
 */
@Data
@TableName("t_singer_income")
public class SingerIncome {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 收益归属歌手 */
    private Long singerId;

    /** 收入来源：TIP / PURCHASE */
    private String bizType;

    /** 业务流水号（打赏/购曲的钱包流水号），便于对账与幂等 */
    private String bizNo;

    /** 收入星币数 */
    private Long coins;

    /** PENDING / SETTLED / WITHDRAWN */
    private String status;

    /** 账期 yyyy-MM */
    private String billMonth;

    /** 结算批次号（结算后才有） */
    private String settleBatch;

    /** 结算时间 */
    private LocalDateTime settleTime;

    /** 分成口径说明（会员收听占比 / 广告播放占比等） */
    private String remark;

    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填 */
    private LocalDateTime createTime;
}
