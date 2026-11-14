package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台公告 / 信息推送（SRS ADM-04，表 t_notice）。
 *
 * <p>支持草稿、编辑、发布与定向群体；发布时按目标群体展开写入 t_notification。</p>
 */
@Data
@TableName("t_notice")
public class Notice {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    private String content;

    /** 公告类型：system/activity/audit/vip/interact（展示用） */
    private String noticeType;

    /** 目标群体：ALL / USER / CREATOR / SPECIFIED */
    private String targetGroup;

    /** 指定用户 ID，逗号分隔（targetGroup=SPECIFIED 时有效，最多 500 人） */
    private String targetUserIds;

    /** DRAFT / PUBLISHED */
    private String status;

    /** 有效期天数，0 表示长期有效 */
    private Integer expireDays;

    private Long publisherId;

    private LocalDateTime publishTime;

    /** 实际送达人数 */
    private Integer delivered;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
