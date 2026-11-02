package com.fantasy.user.service;

import com.fantasy.user.dto.NotificationSettingsVO;
import com.fantasy.user.dto.UpdateNotificationSettingsRequest;

import java.util.List;

/**
 * 用户设置（消息通知偏好）
 */
public interface UserSettingsService {

    /** 读取通知偏好，首次访问时按默认值（全部开启）初始化 */
    NotificationSettingsVO getNotificationSettings(Long userId);

    /** 局部更新通知偏好，未传字段保持不变 */
    NotificationSettingsVO updateNotificationSettings(Long userId, UpdateNotificationSettingsRequest request);

    /**
     * 按通知偏好过滤用户ID（SVC-11 消息偏好联动）：返回偏好仍开启的用户。
     * <p>没有设置记录的用户按默认（开启）处理；pref 取 like/comment/follow/msg/system，
     * 无法识别的 pref 原样放行（fail-open）。</p>
     */
    List<Long> filterAllowedByPref(List<Long> userIds, String pref);
}
