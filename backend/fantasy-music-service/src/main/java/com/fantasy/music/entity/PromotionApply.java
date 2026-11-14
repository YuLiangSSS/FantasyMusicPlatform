package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 推广委托（MySQL：t_promotion_apply，SRS CRE-06「委托平台进行宣传」）。
 *
 * <p>歌手把自己的作品委托平台推广并支付预算（星币）；管理员审核通过即投放，
 * 驳回则把预算原路退还歌手钱包。</p>
 */
@Data
@TableName("t_promotion_apply")
public class PromotionApply {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long singerId;

    /** 委托标题 */
    private String title;

    /** 推广歌曲 */
    private Long songId;

    /** 歌曲名快照 */
    private String songTitle;

    /** 预算（星币） */
    private Long budgetCoin;

    /** PENDING / APPROVED / REJECTED */
    private String status;

    /** 歌手填写的说明 */
    private String note;

    /** 管理员审核备注 */
    private String handleNote;

    private Long operatorId;

    private LocalDateTime handleTime;

    /** 钱包扣费流水号（驳回退款时复用） */
    private String tradeNo;

    /** 投放开始日期（SRS CRE-06） */
    private LocalDate startDate;

    /** 投放结束日期 */
    private LocalDate endDate;

    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填 */
    private LocalDateTime createTime;
}
