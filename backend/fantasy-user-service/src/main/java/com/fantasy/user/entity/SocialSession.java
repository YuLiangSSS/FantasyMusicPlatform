package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 私信会话（SVC-08 soc_chat_session）。
 *
 * <p>一个人对每个聊天对象有一条记录：最后一条消息摘要、未读数、置顶、免打扰。
 * 发消息时双向 upsert，读消息时把自己的未读清零。</p>
 */
@Data
@TableName("t_social_session")
public class SocialSession implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long peerId;

    private Long lastMessageId;

    /** 最后一条消息摘要（太长会截断，仅用于列表展示） */
    private String lastContent;

    /** 1 = 最后一条是我发的 */
    private Integer lastFromMe;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime lastTime;

    private Integer unread;

    private Integer pinned;

    private Integer muted;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
}
