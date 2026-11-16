package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.user.dto.NotificationSettingsVO;
import com.fantasy.user.dto.UpdateNotificationSettingsRequest;
import com.fantasy.user.entity.UserSettings;
import com.fantasy.user.mapper.UserSettingsMapper;
import com.fantasy.user.service.UserSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserSettingsServiceImpl implements UserSettingsService {

    private final UserSettingsMapper userSettingsMapper;

    @Override
    public NotificationSettingsVO getNotificationSettings(Long userId) {
        return toVO(loadOrCreate(userId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public NotificationSettingsVO updateNotificationSettings(Long userId, UpdateNotificationSettingsRequest request) {
        UserSettings settings = loadOrCreate(userId);
        boolean changed = false;
        if (request.getNotifyComment() != null) {
            settings.setNotifyComment(request.getNotifyComment());
            changed = true;
        }
        if (request.getNotifyLike() != null) {
            settings.setNotifyLike(request.getNotifyLike());
            changed = true;
        }
        if (request.getNotifyFollow() != null) {
            settings.setNotifyFollow(request.getNotifyFollow());
            changed = true;
        }
        if (request.getNotifyMsg() != null) {
            settings.setNotifyMsg(request.getNotifyMsg());
            changed = true;
        }
        if (request.getNotifySystem() != null) {
            settings.setNotifySystem(request.getNotifySystem());
            changed = true;
        }
        if (request.getPreferredQuality() != null) {
            String q = request.getPreferredQuality().trim().toUpperCase();
            if (!java.util.Set.of("STANDARD", "HQ", "LOSSLESS").contains(q)) {
                throw new com.fantasy.common.exception.BizException("音质偏好参数不正确");
            }
            settings.setPreferredQuality(q);
            changed = true;
        }
        if (changed) {
            userSettingsMapper.updateById(settings);
            log.info("[通知偏好] userId={} comment={} like={} follow={} msg={} system={}", userId,
                    settings.getNotifyComment(), settings.getNotifyLike(), settings.getNotifyFollow(),
                    settings.getNotifyMsg(), settings.getNotifySystem());
            // 回查一次，拿到数据库 ON UPDATE 后的最新更新时间
            UserSettings latest = userSettingsMapper.selectById(settings.getId());
            if (latest != null) {
                settings = latest;
            }
        }
        return toVO(settings);
    }

    /** 查询设置，不存在则按默认值创建（全部开启） */
    private UserSettings loadOrCreate(Long userId) {
        UserSettings settings = userSettingsMapper.selectOne(new LambdaQueryWrapper<UserSettings>()
                .eq(UserSettings::getUserId, userId)
                .last("limit 1"));
        if (settings != null) {
            return settings;
        }
        UserSettings fresh = new UserSettings();
        fresh.setUserId(userId);
        fresh.setNotifyComment(Boolean.TRUE);
        fresh.setNotifyLike(Boolean.TRUE);
        fresh.setNotifyFollow(Boolean.TRUE);
        fresh.setNotifyMsg(Boolean.TRUE);
        fresh.setNotifySystem(Boolean.TRUE);
        fresh.setPreferredQuality("STANDARD");
        try {
            userSettingsMapper.insert(fresh);
            return fresh;
        } catch (DuplicateKeyException e) {
            // 并发首次访问时唯一索引会拦下重复插入，重新读取即可
            log.debug("[通知偏好] 并发初始化，改为读取 userId={}", userId);
            UserSettings exists = userSettingsMapper.selectOne(new LambdaQueryWrapper<UserSettings>()
                    .eq(UserSettings::getUserId, userId)
                    .last("limit 1"));
            return exists == null ? fresh : exists;
        }
    }

    @Override
    public List<Long> filterAllowedByPref(List<Long> userIds, String pref) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        java.util.function.Function<UserSettings, Boolean> flag = prefFlag(pref);
        if (flag == null) {
            // 未知偏好原样放行，避免误吞消息
            return userIds;
        }
        List<UserSettings> settingsList = userSettingsMapper.selectList(new LambdaQueryWrapper<UserSettings>()
                .in(UserSettings::getUserId, userIds));
        java.util.Map<Long, UserSettings> byUser = settingsList.stream()
                .collect(java.util.stream.Collectors.toMap(UserSettings::getUserId, s -> s, (a, b) -> a));
        List<Long> allowed = new java.util.ArrayList<>();
        for (Long userId : userIds) {
            UserSettings settings = byUser.get(userId);
            // 没有设置记录 = 默认全部开启
            if (settings == null || Boolean.TRUE.equals(flag.apply(settings))) {
                allowed.add(userId);
            }
        }
        return allowed;
    }

    /** pref 字符串 -> 对应偏好开关；无法识别返回 null */
    private static java.util.function.Function<UserSettings, Boolean> prefFlag(String pref) {
        if (pref == null) {
            return null;
        }
        return switch (pref.trim().toLowerCase()) {
            case "comment" -> UserSettings::getNotifyComment;
            case "like" -> UserSettings::getNotifyLike;
            case "follow" -> UserSettings::getNotifyFollow;
            case "msg" -> UserSettings::getNotifyMsg;
            case "system" -> UserSettings::getNotifySystem;
            default -> null;
        };
    }

    private NotificationSettingsVO toVO(UserSettings settings) {
        NotificationSettingsVO vo = new NotificationSettingsVO();
        vo.setNotifyComment(Boolean.TRUE.equals(settings.getNotifyComment()));
        vo.setNotifyLike(Boolean.TRUE.equals(settings.getNotifyLike()));
        vo.setNotifyFollow(Boolean.TRUE.equals(settings.getNotifyFollow()));
        vo.setNotifyMsg(Boolean.TRUE.equals(settings.getNotifyMsg()));
        vo.setNotifySystem(Boolean.TRUE.equals(settings.getNotifySystem()));
        vo.setPreferredQuality(settings.getPreferredQuality() == null ? "STANDARD" : settings.getPreferredQuality());
        vo.setUpdateTime(settings.getUpdateTime());
        return vo;
    }
}
