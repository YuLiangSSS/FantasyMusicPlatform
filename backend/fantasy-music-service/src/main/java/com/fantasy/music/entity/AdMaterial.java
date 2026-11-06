package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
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

    /** 点击跳转地址 */
    private String linkUrl;

    /** 需要的观看时长（秒），不低于 15 */
    private Integer durationSeconds;

    /** ENABLED / DISABLED */
    private String status;

    /** 权重（越大越容易被选中） */
    private Integer weight;

    private Long createBy;

    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填 */
    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
