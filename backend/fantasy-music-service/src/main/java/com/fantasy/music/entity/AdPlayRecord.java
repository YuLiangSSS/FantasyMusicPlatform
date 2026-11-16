package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 广告播放记录（MySQL：t_ad_play_record，SRS ADM-05）。
 *
 * <p>每次播放都记一条尝试；只有实际观看满 15 秒（counted=1）才计入广告播放量，
 * 广告数据看板与每周均衡投放都只统计 counted=1 的记录。</p>
 */
@Data
@TableName("t_ad_play_record")
public class AdPlayRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long adId;

    private Long userId;

    private Long songId;

    /** 本次实际观看秒数 */
    private Integer watchedSeconds;

    /** 是否计入有效播放（满 15 秒） */
    private Integer counted;

    private LocalDateTime createTime;
}
