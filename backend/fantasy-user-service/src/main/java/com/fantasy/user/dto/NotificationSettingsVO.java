package com.fantasy.user.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 消息通知偏好
 */
@Data
public class NotificationSettingsVO {

    private Boolean notifyComment;

    private Boolean notifyLike;

    private Boolean notifyFollow;

    private Boolean notifyMsg;

    private Boolean notifySystem;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
}
