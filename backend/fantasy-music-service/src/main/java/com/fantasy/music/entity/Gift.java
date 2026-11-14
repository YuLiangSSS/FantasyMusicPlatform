package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 打赏礼物目录（SRS SET-01，表 t_gift）。
 */
@Data
@TableName("t_gift")
public class Gift {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    /** 礼物图标（emoji 或图片地址） */
    private String icon;

    /** 单价（星币） */
    private Long priceCoin;

    private String description;

    /** ENABLED / DISABLED */
    private String status;

    private Integer sortNo;

    private LocalDateTime createTime;
}
