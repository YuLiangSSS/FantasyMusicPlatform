package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 广告点击记录（MySQL：t_ad_click_record，SRS ADM-05，用于 CTR 统计） */
@Data
@TableName("t_ad_click_record")
public class AdClickRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long adId;

    private Long userId;

    private Long songId;

    private LocalDateTime createTime;
}
