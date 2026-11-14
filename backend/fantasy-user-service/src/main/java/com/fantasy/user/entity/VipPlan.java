package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** VIP 套餐（SRS VIP-02：支持上下架与按月粒度） */
@Data
@TableName("t_vip_plan")
public class VipPlan implements Serializable {

    /** 套餐 ID 沿用 101/102/... 编码，不自动生成 */
    @TableId(type = IdType.INPUT)
    private Long id;

    private String name;

    /** VIP / SVIP */
    private String tier;

    private Integer days;

    /** 按月粒度：1/3/6/12，0 表示按天 */
    private Integer months;

    private BigDecimal price;

    private String badge;

    private Integer recommended;

    /** 0 已下架 / 1 在售 */
    private Integer enabled;

    private Integer sort;

    private String description;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
