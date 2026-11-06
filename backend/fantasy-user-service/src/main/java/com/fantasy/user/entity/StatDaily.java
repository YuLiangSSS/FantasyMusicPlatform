package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 平台日统计快照（MySQL：t_stat_daily，SRS ADM-01「平台数据看板」）。
 *
 * <p>每次打开看板/手动刷新时 upsert 当天一行，看板趋势直接读最近 N 天，
 * 避免每次都对流水表做全量聚合。</p>
 */
@Data
@TableName("t_stat_daily")
public class StatDaily {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 统计日期（唯一） */
    private LocalDate statDate;

    /** 新增用户 */
    private Long newUsers;

    /** 活跃用户（当天有播放行为） */
    private Long activeUsers;

    /** 播放次数 */
    private Long playCount;

    /** 星币充值收入（元） */
    private BigDecimal rechargeAmount;

    /** 会员订单收入（元） */
    private BigDecimal vipAmount;

    /** 打赏总额（星币） */
    private Long tipCoins;

    /** 收费单曲成交笔数 */
    private Long purchaseCount;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
