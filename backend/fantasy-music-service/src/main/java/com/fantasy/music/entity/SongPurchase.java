package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 收费单曲购买记录（MySQL：t_song_purchase，SRS VIP-03「购买收费歌曲」）。
 *
 * <p>同一用户同一首歌只允许一条记录（唯一索引 uk_user_song），
 * 购买成功后该用户播放 / 下载不再受 30 秒试听限制。</p>
 */
@Data
@TableName("t_song_purchase")
public class SongPurchase {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long songId;

    /** 成交时价格（星币），用于对账与后续退款 */
    private Long priceCoin;

    /** 钱包流水号（t_wallet_tx.biz_no），便于逐笔勾稽 */
    private String tradeNo;

    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填（music-service 没有全局 MetaObjectHandler） */
    private LocalDateTime createTime;
}
