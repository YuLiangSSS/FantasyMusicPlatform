package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内消息通知实体（MySQL：t_notification）
 * <p>
 * type = reply：楼中楼回复通知，biz_id = 回复评论ID，content = 回复内容快照；
 * type = like：点赞通知，biz_id = 被点赞评论ID，content = 被点赞评论原文快照；
 * type = system：平台公告，title = 公告标题，expire_time = 公告有效期。
 * </p>
 */
@Data
@TableName("t_notification")
public class Notification {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 接收人ID */
    private Long receiverId;

    /** 发送人ID（系统公告为 null） */
    private Long senderId;

    /** 接收者角色：USER / ADMIN（预留管理员待办通知） */
    private String receiverRole;

    /** 消息类型：reply / like / system / admin_appeal / admin_report */
    private String type;

    /** 分类：interact=互动，system=系统通知 */
    private String category;

    /** 消息标题（公告标题等） */
    private String title;

    /** 消息内容（被回复/被点赞的评论原文快照） */
    private String content;

    /** 关联业务ID（评论ID等） */
    private Long bizId;

    /** 关联公告ID（t_notice.id，用于公告撤回时批量下架） */
    private Long noticeId;

    /** 关联歌曲ID（前端跳转 /song/{id}） */
    private Long songId;

    /** 是否已读 */
    private Boolean isRead;

    /** 是否已删除（逻辑删除，接收人删除后不再出现在消息中心） */
    private Boolean isDeleted;

    /** 是否已撤回（发送者 2 分钟内可撤回） */
    private Boolean isRecalled;

    /** 撤回时间 */
    private LocalDateTime recallTime;

    /** 过期时间（公告有效期，null 表示永不过期） */
    private LocalDateTime expireTime;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
