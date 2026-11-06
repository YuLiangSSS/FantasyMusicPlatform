package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 广告观看记录 / 单曲解锁（MySQL：t_ad_view_record，SRS VIP-05「看广告免费听付费歌曲」）。
 *
 * <p>规则（BR-13）：观看 ≥15 秒才解锁；解锁只对当前歌曲有效、有效期 1 小时；
 * 同一用户同一首歌每天最多解锁 3 次。</p>
 */
@Data
@TableName("t_ad_view_record")
public class AdViewRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long songId;

    private Long adId;

    /** 本次实际观看秒数 */
    private Integer watchedSeconds;

    /** 解锁过期时间（now + 1 小时） */
    private LocalDateTime unlockExpireTime;

    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填 */
    private LocalDateTime createTime;
}
