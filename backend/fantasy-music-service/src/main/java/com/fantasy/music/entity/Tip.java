package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 打赏歌手记录（MySQL：t_tip，SRS SET-01「打赏歌手」）。
 *
 * <p>打赏用星币结算：先调 user-service 内部接口扣买家星币，再写本表；
 * 歌手侧的收入由 {@code /api/music/creator/dashboard} 汇总，后续接收益结算（SET-03）。</p>
 */
@Data
@TableName("t_tip")
public class Tip {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 打赏人 */
    private Long fromUserId;

    /** 打赏人昵称快照（送礼播报展示） */
    private String fromUserName;

    /** 被打赏的歌手（cre_singer_info.id） */
    private Long singerId;

    /** 关联歌曲（可选，从歌曲页打赏时带上） */
    private Long songId;

    /** 打赏星币数（礼物单价 × 数量） */
    private Long coins;

    /** 礼物ID / 名称快照 / 数量（SRS SET-01 礼物目录） */
    private Long giftId;
    private String giftName;
    private Integer quantity;

    /** 留言 */
    private String remark;

    /** 歌手 / 送礼人的文字感谢回复（送礼播报展示） */
    private String replyContent;

    private Long replyBy;

    private String replyByName;

    private LocalDateTime replyTime;

    /** 钱包流水号（t_wallet_tx.biz_no），便于对账 */
    private String tradeNo;

    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填（music-service 没有全局 MetaObjectHandler） */
    private LocalDateTime createTime;
}
