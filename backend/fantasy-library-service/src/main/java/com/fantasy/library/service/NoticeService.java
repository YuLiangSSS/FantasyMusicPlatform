package com.fantasy.library.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.library.client.UserClient;
import com.fantasy.library.dto.NoticeSaveRequest;
import com.fantasy.library.entity.Notice;
import com.fantasy.library.entity.Notification;
import com.fantasy.library.mapper.NoticeMapper;
import com.fantasy.library.mapper.NotificationMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 平台公告 / 信息推送管理（SRS ADM-04）。
 *
 * <p>支持草稿、编辑、发布与四类目标群体（全体 / 普通用户 / 音乐创作者 / 指定用户 ≤500）；
 * 发布时按目标群体展开写入 t_notification，并沿用消息偏好过滤。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NoticeService {

    private static final int MAX_SPECIFIED = 500;
    private static final int MAX_PAGE_SIZE = 50;
    /** 首页最多展示的生效公告条数 */
    private static final int HOME_ACTIVE_LIMIT = 5;
    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String STATUS_REVOKED = "REVOKED";

    private final NoticeMapper noticeMapper;
    private final NotificationMapper notificationMapper;
    private final UserClient userClient;

    /**
     * 首页展示用：当前正在生效（已发布且未过期）的平台公告。
     *
     * <p>面向所有访客（含未登录），只看公告本体，不依赖某个用户的收件箱；
     * 按发布时间倒序，最多返回 {@value #HOME_ACTIVE_LIMIT} 条。</p>
     */
    public List<Notice> activeForHome() {
        LocalDateTime now = LocalDateTime.now();
        return noticeMapper.selectList(new LambdaQueryWrapper<Notice>()
                .eq(Notice::getStatus, STATUS_PUBLISHED)
                // 有效期：expireDays=0 表示长期有效；否则按发布时间 + 有效天数判断是否仍在有效期内
                .and(w -> w.eq(Notice::getExpireDays, 0)
                        .or()
                        .isNull(Notice::getPublishTime)
                        .or()
                        .apply("publish_time + INTERVAL expire_days DAY > {0}", now))
                .orderByDesc(Notice::getPublishTime)
                .orderByDesc(Notice::getId)
                .last("limit " + HOME_ACTIVE_LIMIT));
    }

    public PageResult<Notice> page(String status, int page, int size) {
        long current = Math.max(page, 1);
        long pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        LambdaQueryWrapper<Notice> wrapper = new LambdaQueryWrapper<Notice>()
                .eq(StringUtils.hasText(status), Notice::getStatus,
                        StringUtils.hasText(status) ? status.trim().toUpperCase(Locale.ROOT) : null)
                .orderByDesc(Notice::getId);
        Page<Notice> result = noticeMapper.selectPage(new Page<>(current, pageSize), wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), current, pageSize);
    }

    /** 新建或修改草稿 */
    @Transactional(rollbackFor = Exception.class)
    public Notice save(Long adminId, Long id, NoticeSaveRequest request) {
        String group = normalizeGroup(request.getTargetGroup());
        List<Long> targets = normalizeTargets(request.getTargetUserIds());
        if ("SPECIFIED".equals(group) && targets.isEmpty()) {
            throw new BizException("请至少指定一个推送用户");
        }
        if (targets.size() > MAX_SPECIFIED) {
            throw new BizException("指定用户最多 " + MAX_SPECIFIED + " 人");
        }
        Notice notice = id == null ? new Notice() : requireNotice(id);
        if (id != null && !STATUS_DRAFT.equals(notice.getStatus())) {
            throw new BizException("已发布的公告不可修改");
        }
        notice.setTitle(request.getTitle().trim());
        notice.setContent(request.getContent().trim());
        notice.setNoticeType(StringUtils.hasText(request.getNoticeType())
                ? request.getNoticeType().trim().toLowerCase(Locale.ROOT) : "system");
        notice.setTargetGroup(group);
        notice.setTargetUserIds(targets.isEmpty() ? null : join(targets));
        notice.setExpireDays(request.getExpireDays() == null ? 0 : Math.max(0, request.getExpireDays()));
        notice.setPublisherId(adminId);
        notice.setStatus(STATUS_DRAFT);
        if (id == null) {
            noticeMapper.insert(notice);
        } else {
            noticeMapper.updateById(notice);
        }
        return noticeMapper.selectById(notice.getId());
    }

    /** 发布：按目标群体展开投递并记录送达人数 */
    @Transactional(rollbackFor = Exception.class)
    public int publish(Long adminId, Long id) {
        Notice notice = requireNotice(id);
        if (!STATUS_DRAFT.equals(notice.getStatus())) {
            throw new BizException("该公告已发布");
        }
        List<Long> userIds = resolveTargets(notice);
        if (userIds.isEmpty()) {
            throw new BizException("没有符合条件的接收用户");
        }
        LocalDateTime expireTime = notice.getExpireDays() != null && notice.getExpireDays() > 0
                ? LocalDateTime.now().plusDays(notice.getExpireDays()) : null;
        int delivered = 0;
        for (Long receiverId : userIds) {
            Notification notification = new Notification();
            notification.setReceiverId(receiverId);
            notification.setSenderId(adminId);
            notification.setReceiverRole("USER");
            notification.setType("system");
            notification.setCategory("system");
            notification.setTitle(notice.getTitle());
            notification.setContent(notice.getContent());
            notification.setNoticeId(notice.getId());
            notification.setIsRead(false);
            notification.setExpireTime(expireTime);
            notificationMapper.insert(notification);
            delivered++;
        }
        Notice update = new Notice();
        update.setId(notice.getId());
        update.setStatus(STATUS_PUBLISHED);
        update.setDelivered(delivered);
        update.setPublishTime(LocalDateTime.now());
        noticeMapper.updateById(update);
        log.info("[公告] 管理员 {} 发布公告 {}「{}」群体={} 送达={}",
                adminId, notice.getId(), notice.getTitle(), notice.getTargetGroup(), delivered);
        return delivered;
    }

    public void delete(Long id) {
        Notice notice = requireNotice(id);
        if (!STATUS_DRAFT.equals(notice.getStatus())) {
            throw new BizException("已发布的公告不可删除");
        }
        noticeMapper.deleteById(id);
    }

    /** 撤回已发布公告（SRS MSG-01）：收件箱中的公告消息逻辑删除，公告置为 REVOKED */
    @Transactional(rollbackFor = Exception.class)
    public int revoke(Long adminId, Long id) {
        Notice notice = requireNotice(id);
        if (!STATUS_PUBLISHED.equals(notice.getStatus())) {
            throw new BizException("只有已发布的公告可以撤回");
        }
        int removed = notificationMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Notification>()
                .eq(Notification::getNoticeId, notice.getId())
                .eq(Notification::getIsDeleted, false)
                .set(Notification::getIsDeleted, true));
        Notice update = new Notice();
        update.setId(notice.getId());
        update.setStatus(STATUS_REVOKED);
        noticeMapper.updateById(update);
        log.info("[公告] 管理员 {} 撤回公告 {}「{}」，下架收件 {} 条", adminId, notice.getId(), notice.getTitle(), removed);
        return removed;
    }

    // ---------------------------------------------------------------- 私有

    private List<Long> resolveTargets(Notice notice) {
        List<Long> ids;
        switch (notice.getTargetGroup()) {
            case "ALL" -> ids = resultOf(userClient.adminUserIds());
            case "USER" -> ids = resultOf(userClient.userIdsByRole("USER"));
            case "CREATOR" -> ids = resultOf(userClient.userIdsByRole("ARTIST"));
            case "SPECIFIED" -> ids = parseIds(notice.getTargetUserIds());
            default -> ids = List.of();
        }
        if (ids.isEmpty()) {
            return List.of();
        }
        return filterByPref(ids);
    }

    private List<Long> filterByPref(List<Long> ids) {
        try {
            Result<List<Long>> result = userClient.settingsAllowed(
                    Map.of("userIds", ids, "pref", "system"));
            if (result != null && result.isOk() && result.getData() != null) {
                return result.getData();
            }
        } catch (Exception e) {
            log.warn("[公告] 通知偏好过滤失败，按原列表投递 size={}：{}", ids.size(), e.getMessage());
        }
        return ids;
    }

    private List<Long> resultOf(Result<List<Long>> result) {
        if (result == null || !result.isOk() || result.getData() == null) {
            throw new BizException("用户服务返回异常，请稍后重试");
        }
        return result.getData();
    }

    private Notice requireNotice(Long id) {
        Notice notice = noticeMapper.selectById(id);
        if (notice == null) {
            throw new BizException("公告不存在");
        }
        return notice;
    }

    private String normalizeGroup(String raw) {
        String value = StringUtils.hasText(raw) ? raw.trim().toUpperCase(Locale.ROOT) : "";
        if (!Set.of("ALL", "USER", "CREATOR", "SPECIFIED").contains(value)) {
            throw new BizException("推送对象只能是 ALL / USER / CREATOR / SPECIFIED");
        }
        return value;
    }

    private List<Long> normalizeTargets(List<Long> raw) {
        if (raw == null) {
            return List.of();
        }
        Set<Long> set = new LinkedHashSet<>();
        for (Long id : raw) {
            if (id != null && id > 0) {
                set.add(id);
            }
        }
        return new ArrayList<>(set);
    }

    private String join(List<Long> ids) {
        return ids.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse(null);
    }

    private List<Long> parseIds(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String part : raw.split(",")) {
            try {
                long id = Long.parseLong(part.trim());
                if (id > 0) ids.add(id);
            } catch (NumberFormatException ignored) {
                // 忽略非法 ID
            }
        }
        return ids;
    }
}
