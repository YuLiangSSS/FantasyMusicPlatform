package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 收益分成规则（MySQL：t_share_rule，SRS SET-03）。
 *
 * <p>四类收入各有一条规则：TIP 打赏、PURCHASE 购曲、MEMBERSHIP 会员费、AD 广告；
 * ratePercent 为创作者（歌手）分成比例，平台拿剩余部分。</p>
 */
@Data
@TableName("t_share_rule")
public class ShareRule {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** TIP / PURCHASE / MEMBERSHIP / AD */
    private String ruleType;

    private String ruleName;

    /** 创作者分成比例（0~100） */
    private Integer ratePercent;

    private String description;

    private Long updateBy;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
