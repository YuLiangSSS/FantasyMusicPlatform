package com.fantasy.user.dto;

import lombok.Data;

/**
 * 更新消息通知偏好：字段为 null 表示不修改
 */
@Data
public class UpdateNotificationSettingsRequest {

    private Boolean notifyComment;

    private Boolean notifyLike;

    private Boolean notifyFollow;

    private Boolean notifyMsg;

    private Boolean notifySystem;

    /** 默认音质偏好：STANDARD / HQ / LOSSLESS（ACC-03） */
    private String preferredQuality;
}
