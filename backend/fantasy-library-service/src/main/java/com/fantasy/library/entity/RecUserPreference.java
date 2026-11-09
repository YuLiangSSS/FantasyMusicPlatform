package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户偏好（SVC-10：rec_user_preference）。
 *
 * <p>由近 N 天的播放/收藏行为按曲风加权算出，供「猜你喜欢」召回与周报复用；
 * 之前只有实时计算、没有落库，导致每次请求都要重算且无法沉淀。</p>
 */
@Data
@TableName("rec_user_preference")
public class RecUserPreference {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    /** 权重最高的曲风 */
    private String topGenre;
    /** 曲风权重 JSON：{"电子":12,"流行":7} */
    private String genreJson;
    private Integer playCount;
    private Integer favoriteCount;
    private Integer windowDays;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
