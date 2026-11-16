package com.fantasy.library.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 消息通知卡片 VO
 * <p>senderNickname / senderAvatar / songTitle 由后端跨服务补全，前端直接渲染。</p>
 */
@Data
public class NotificationVO {

    private Long id;

    /** 发送人ID（系统公告为 null） */
    private Long senderId;

    /** 发送人昵称（系统公告为 null） */
    private String senderNickname;

    /** 发送人头像 */
    private String senderAvatar;

    /** 消息类型：reply / like / system */
    private String type;

    /** 分类：interact / system */
    private String category;

    /** 消息标题（公告标题等） */
    private String title;

    /** 消息内容（被回复/被点赞的评论原文快照） */
    private String content;

    /** 关联业务ID（评论ID等） */
    private Long bizId;

    /** 关联歌曲ID（前端跳转 /song/{id}） */
    private Long songId;

    /** 关联歌曲标题（卡片展示用，可能为 null） */
    private String songTitle;

    /** 是否已读 */
    private Boolean isRead;

    /** 公告过期时间（null 表示永不过期） */
    private LocalDateTime expireTime;

    /** 是否已撤回（撤回后前端展示占位文案） */
    private Boolean isRecalled;

    private java.time.LocalDateTime recallTime;

    private LocalDateTime createTime;
}
