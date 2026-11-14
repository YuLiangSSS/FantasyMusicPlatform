package com.fantasy.user.dto;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * VIP 套餐（服务端静态常量，不落库）
 */
@Data
public class VipPlanVO implements Serializable {

    private Long id;

    private String name;

    /** VIP（普通）/ SVIP（超级） */
    private String tier;

    /** 展示名称：普通会员 / 超级会员 */
    private String tierName;

    private Integer days;

    /** 按月粒度：1/3/6/12，0 表示按天（SRS VIP-02） */
    private Integer months;

    private BigDecimal price;

    /** 划线价 = 现价 * 1.25，按分四舍五入 */
    private BigDecimal originPrice;

    /** 角标：尝鲜 / 热门 / 超值 / 最划算 */
    private String badge;

    /** 是否推荐 */
    private Boolean recommended;

    /** 一句话权益说明 */
    private String desc;
}
