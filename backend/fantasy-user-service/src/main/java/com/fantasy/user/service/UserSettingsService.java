package com.fantasy.user.service;

import com.fantasy.user.dto.NotificationSettingsVO;
import com.fantasy.user.dto.UpdateNotificationSettingsRequest;

/**
 * 用户设置（消息通知偏好）
 */
public interface UserSettingsService {

    /** 读取通知偏好，首次访问时按默认值（全部开启）初始化 */
    NotificationSettingsVO getNotificationSettings(Long userId);

    /** 局部更新通知偏好，未传字段保持不变 */
    NotificationSettingsVO updateNotificationSettings(Long userId, UpdateNotificationSettingsRequest request);
}
