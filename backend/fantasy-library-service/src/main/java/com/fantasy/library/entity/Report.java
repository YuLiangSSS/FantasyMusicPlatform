package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 内容举报工单（MySQL：t_report，SRS SOC-05 提交举报 / ADM-06 举报处理）。
 *
 * <p>targetType 支持 SONG（歌曲）/ COMMENT（评论）/ USER（用户）；
 * 提交时把被举报对象的标题、作者快照进工单，后续对象被删除也不影响工单可读。
 * status：PENDING 待处理 → ACCEPTED 已受理（成立）/ REJECTED 已驳回（不成立）。</p>
 */
@Data
@TableName("t_report")
public class Report {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 举报人 */
    private Long reporterId;

    /** 举报人用户名快照（管理员列表直接展示，避免跨服务查询） */
    private String reporterName;

    /** 被举报对象类型：SONG / COMMENT / USER */
    private String targetType;

    /** 被举报对象ID */
    private Long targetId;

    /** 被举报对象标题快照（歌名 / 评论摘要 / 用户标识） */
    private String targetTitle;

    /** 被举报对象的作者用户ID（用户类型即被举报用户本人；歌曲未知时为 null） */
    private Long targetUserId;

    /** 举报原因：INFRINGE / PORN / ABUSE / SPAM / ILLEGAL / OTHER */
    private String reason;

    /** 补充说明 */
    private String detail;

    /** 举证材料图片地址，逗号分隔（最多 3 张） */
    private String evidenceUrls;

    /** 处理状态：PENDING / VERIFYING / ACCEPTED / REJECTED / MERGED */
    private String status;

    /** 处理人（管理员） */
    private Long handlerId;

    /** 处理备注 */
    private String handleNote;

    /** 处理时间 */
    private LocalDateTime handleTime;

    /** 合并处理时并入的主工单ID（SRS ADM-06） */
    private Long mergeIntoId;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
