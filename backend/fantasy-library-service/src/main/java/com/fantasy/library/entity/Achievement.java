package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 成就定义（MySQL：t_achievement，SRS REC-04「查看听歌成就」）。
 *
 * <p>metric 决定统计口径：PLAY_COUNT 播放次数 / LISTEN_MINUTES 收听分钟 /
 * FAVORITE_COUNT 收藏数 / COMMENT_COUNT 评论数 / GENRE_COUNT 曲风数 / ARTIST_COUNT 歌手数；
 * threshold 是解锁门槛，达到即自动解锁。</p>
 */
@Data
@TableName("t_achievement")
public class Achievement {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 唯一编码，便于前端与测试引用 */
    private String code;

    private String name;

    private String description;

    /** 图标名（前端 AppIcon） */
    private String icon;

    /** 统计口径 */
    private String metric;

    /** 解锁门槛 */
    private Long threshold;

    private Integer sortNo;

    private Boolean enabled;
}
