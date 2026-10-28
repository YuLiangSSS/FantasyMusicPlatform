package com.fantasy.library.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 未读消息数量（铃铛红点与消息中心 Tab 角标使用）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationCountsVO {

    /** 未读总数 */
    private long total;

    /** 互动未读数（回复 + 点赞） */
    private long interact;

    /** 系统通知未读数（公告） */
    private long system;
}
