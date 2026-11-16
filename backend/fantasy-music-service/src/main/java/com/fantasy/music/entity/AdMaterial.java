package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 广告素材（MySQL：t_ad_material，SRS ADM-05「广告发布」）。
 *
 * <p>后台投放素材，播放页「看广告免费听」时随机取一条启用中的广告展示。</p>
 */
@Data
@TableName("t_ad_material")
public class AdMaterial {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    /** 广告主名称 */
    private String advertiser;

    /** 素材图/视频封面 */
    private String coverUrl;

    /** 广告视频地址（后台本地上传，播放页优先播放视频） */
    private String videoUrl;

    /** 点击跳转地址 */
    private String linkUrl;

    /** 需要的观看时长（秒），不低于 15 */
    private Integer durationSeconds;

    /** ENABLED / DISABLED */
    private String status;

    /** 权重（越大越容易被选中） */
    private Integer weight;

    /** 广告类型：REWARD 激励视频 / BANNER 横幅 / SPLASH 开屏（SRS ADM-05） */
    private String adType;

    /** 投放预算（星币，按每次观看 1 星币计；0 表示不限） */
    private Long budgetCoin;

    /** 投放开始 / 结束时间（为空表示不限） */
    private LocalDateTime startTime;
    private LocalDateTime endTime;

    private Long createBy;

    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填 */
    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    /** 累计观看次数（列表统计用，不落库） */
    @TableField(exist = false)
    private Long viewCount;

    /** 有效播放次数（观看满 15 秒才计，列表统计用，不落库） */
    @TableField(exist = false)
    private Long playCount;
}
