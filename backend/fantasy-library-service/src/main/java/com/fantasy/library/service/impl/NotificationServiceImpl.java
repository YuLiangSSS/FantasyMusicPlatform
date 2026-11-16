package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.NotificationInternalRequest;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.model.UserVO;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.client.UserClient;
import com.fantasy.library.client.UserGateway;
import com.fantasy.library.constant.NotificationConstants;
import com.fantasy.library.dto.AnnouncementCreateRequest;
import com.fantasy.library.dto.AdminTodoCountVO;
import com.fantasy.library.dto.NotificationCountsVO;
import com.fantasy.library.dto.NotificationVO;
import com.fantasy.library.entity.Comment;
import com.fantasy.library.entity.Notification;
import com.fantasy.library.mapper.NotificationMapper;
import com.fantasy.library.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 消息通知中心实现
 * <p>
 * 读取链路：分页查询 + 跨服务补全发送人昵称/头像、关联歌曲标题（补全失败降级为 null）。
 * 写入链路（评论回复 / 点赞）：单条同步写入，异常只记日志，不影响评论主流程；
 * 公告发布为全量用户循环写入（学生项目数据量小，无需消息队列）。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

    /** 单页消息数量上限 */
    private static final int MAX_PAGE_SIZE = 50;

    /** 公告列表返回条数上限 */
    private static final int MAX_ANNOUNCEMENTS = 50;

    /** 公告单批写入数量（每批 commit 一次，避免单事务过大） */
    private static final int ANNOUNCEMENT_BATCH_SIZE = 200;

    private static final List<String> COMMENT_TYPES =
            List.of(NotificationConstants.TYPE_REPLY, NotificationConstants.TYPE_LIKE);

    private final NotificationMapper notificationMapper;
    private final UserGateway userGateway;
    private final MusicGateway musicGateway;
    private final UserClient userClient;

    @Override
    public NotificationCountsVO unreadCounts(Long userId) {
        long interact = 0;
        long system = 0;
        for (Map<String, Object> row : notificationMapper.countUnreadGroupByCategory(userId)) {
            long cnt = row.get("cnt") instanceof Number number ? number.longValue() : 0;
            if (NotificationConstants.CATEGORY_SYSTEM.equals(row.get("category"))) {
                system += cnt;
            } else {
                interact += cnt;
            }
        }
        return new NotificationCountsVO(interact + system, interact, system);
    }

    @Override
    public PageResult<NotificationVO> page(Long userId, String category, int page, int size) {
        long current = Math.max(page, 1);
        long pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));

        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<Notification>()
                .eq(Notification::getReceiverId, userId)
                .eq(Notification::getIsDeleted, false);
        if (StringUtils.hasText(category)) {
            wrapper.eq(Notification::getCategory, category);
        } else {
            // 普通用户消息列表不包含管理员后台待办（category=admin）
            wrapper.in(Notification::getCategory,
                    List.of(NotificationConstants.CATEGORY_INTERACT, NotificationConstants.CATEGORY_SYSTEM));
        }
        wrapper.orderByDesc(Notification::getCreateTime)
                .orderByDesc(Notification::getId);
        Page<Notification> result = notificationMapper.selectPage(new Page<>(current, pageSize), wrapper);

        List<NotificationVO> records = toVOs(result.getRecords());
        return PageResult.of(records, result.getTotal(), current, pageSize);
    }

    @Override
    public void markRead(Long userId, Long id) {
        Notification notification = notificationMapper.selectById(id);
        if (notification == null || !Objects.equals(notification.getReceiverId(), userId)
                || Boolean.TRUE.equals(notification.getIsDeleted())) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (Boolean.TRUE.equals(notification.getIsRead())) {
            return;
        }
        Notification update = new Notification();
        update.setId(id);
        update.setIsRead(true);
        notificationMapper.updateById(update);
    }

    @Override
    public void markAllRead(Long userId, String category) {
        LambdaUpdateWrapper<Notification> wrapper = new LambdaUpdateWrapper<Notification>()
                .eq(Notification::getReceiverId, userId)
                .eq(Notification::getIsRead, false)
                .eq(Notification::getIsDeleted, false);
        if (StringUtils.hasText(category)) {
            wrapper.eq(Notification::getCategory, category);
        } else {
            wrapper.in(Notification::getCategory,
                    List.of(NotificationConstants.CATEGORY_INTERACT, NotificationConstants.CATEGORY_SYSTEM));
        }
        wrapper.set(Notification::getIsRead, true);
        int updated = notificationMapper.update(null, wrapper);
        log.info("[消息中心] 全部标记已读 userId={} category={} updated={}", userId, category, updated);
    }

    @Override
    public void delete(Long userId, Long id) {
        Notification notification = notificationMapper.selectById(id);
        if (notification == null || !Objects.equals(notification.getReceiverId(), userId)
                || Boolean.TRUE.equals(notification.getIsDeleted())) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        Notification update = new Notification();
        update.setId(id);
        update.setIsDeleted(true);
        notificationMapper.updateById(update);
        log.info("[消息中心] 用户删除消息 userId={} notificationId={}", userId, id);
    }

    @Override
    public void recall(Long userId, Long id, boolean admin) {
        Notification notification = notificationMapper.selectById(id);
        if (notification == null || Boolean.TRUE.equals(notification.getIsDeleted())) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        if (!admin && !Objects.equals(notification.getSenderId(), userId)) {
            throw new BizException(403, "只能撤回自己发送的消息");
        }
        if (Boolean.TRUE.equals(notification.getIsRecalled())) {
            return;
        }
        if (!admin && notification.getCreateTime() != null
                && notification.getCreateTime().isBefore(LocalDateTime.now().minusMinutes(2))) {
            throw new BizException("超过 2 分钟的消息不能撤回");
        }
        Notification update = new Notification();
        update.setId(id);
        update.setIsRecalled(true);
        update.setRecallTime(LocalDateTime.now());
        notificationMapper.updateById(update);
        log.info("[消息中心] 撤回消息 userId={} notificationId={} admin={}", userId, id, admin);
    }

    @Override
    public List<NotificationVO> validAnnouncements(Long userId) {
        List<Notification> records = notificationMapper.selectList(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getReceiverId, userId)
                .eq(Notification::getIsDeleted, false)
                .eq(Notification::getType, NotificationConstants.TYPE_SYSTEM)
                .and(w -> w.isNull(Notification::getExpireTime).or().gt(Notification::getExpireTime, LocalDateTime.now()))
                .orderByDesc(Notification::getCreateTime)
                .orderByDesc(Notification::getId)
                .last("limit " + MAX_ANNOUNCEMENTS));
        return toVOs(records);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int publishAnnouncement(Long adminId, AnnouncementCreateRequest request) {
        String title = request.getTitle() == null ? "" : request.getTitle().trim();
        String content = request.getContent() == null ? "" : request.getContent().trim();
        int expireDays = request.getExpireDays() == null ? 0 : Math.max(0, request.getExpireDays());
        LocalDateTime expireTime = expireDays > 0 ? LocalDateTime.now().plusDays(expireDays) : null;

        List<Long> userIds = userGateway.allUserIds();
        if (userIds.isEmpty()) {
            log.warn("[发布公告] 用户服务返回空列表，公告未投递 adminId={}", adminId);
            return 0;
        }
        // 消息偏好联动（SVC-11）：关闭「系统通知」的用户不投递平台公告
        int beforePref = userIds.size();
        userIds = filterByPref(userIds, "system");
        log.info("[发布公告] 通知偏好过滤 {} -> {}", beforePref, userIds.size());
        if (userIds.isEmpty()) {
            log.warn("[发布公告] 全部用户都关闭了系统通知，公告未投递 adminId={}", adminId);
            return 0;
        }
        // 全量用户循环写入即可（学生项目用户量级无需消息队列），单事务保证全部送达或全部回滚
        int delivered = 0;
        for (int i = 0; i < userIds.size(); i += ANNOUNCEMENT_BATCH_SIZE) {
            List<Long> batch = userIds.subList(i, Math.min(i + ANNOUNCEMENT_BATCH_SIZE, userIds.size()));
            for (Long receiverId : batch) {
                Notification notification = new Notification();
                notification.setReceiverId(receiverId);
                notification.setSenderId(adminId);
                notification.setReceiverRole(NotificationConstants.ROLE_USER);
                notification.setType(NotificationConstants.TYPE_SYSTEM);
                notification.setCategory(NotificationConstants.CATEGORY_SYSTEM);
                notification.setTitle(title);
                notification.setContent(content);
                notification.setIsRead(false);
                notification.setExpireTime(expireTime);
                notificationMapper.insert(notification);
            }
            delivered += batch.size();
        }
        log.info("[发布公告] adminId={} title={} expireDays={} delivered={}", adminId, title, expireDays, delivered);
        return delivered;
    }

    // ---------------------------------------------------------------- 跨服务内部接口

    @Override
    public void internalCreateBatch(NotificationInternalRequest request) {
        if (request == null || request.getReceiverIds() == null || request.getReceiverIds().isEmpty()) {
            return;
        }
        String receiverRole = StringUtils.hasText(request.getReceiverRole())
                ? request.getReceiverRole() : NotificationConstants.ROLE_USER;
        String category = StringUtils.hasText(request.getCategory())
                ? request.getCategory() : NotificationConstants.CATEGORY_SYSTEM;
        // 消息偏好联动（SVC-11）：发给普通用户的系统类消息先按「系统通知」偏好过滤；管理员待办不过滤
        List<Long> receiverIds = request.getReceiverIds();
        if (NotificationConstants.ROLE_USER.equals(receiverRole)
                && NotificationConstants.CATEGORY_SYSTEM.equals(category)) {
            receiverIds = filterByPref(receiverIds, "system");
        }
        if (receiverIds.isEmpty()) {
            log.info("[内部通知] 偏好过滤后无投递对象 type={}", request.getType());
            return;
        }
        for (Long receiverId : receiverIds) {
            if (receiverId == null) {
                continue;
            }
            Notification notification = new Notification();
            notification.setReceiverId(receiverId);
            notification.setSenderId(null);
            notification.setReceiverRole(receiverRole);
            notification.setType(request.getType());
            notification.setCategory(category);
            notification.setTitle(request.getTitle());
            notification.setContent(request.getContent());
            notification.setBizId(request.getBizId());
            notification.setSongId(request.getSongId());
            notification.setIsRead(false);
            notificationMapper.insert(notification);
        }
        log.info("[内部通知] 批量写入 type={} category={} 数量={}",
                request.getType(), category, receiverIds.size());
    }

    @Override
    public void markReadByBiz(String type, Long bizId) {
        if (type == null || bizId == null) {
            return;
        }
        int updated = notificationMapper.update(null, new LambdaUpdateWrapper<Notification>()
                .eq(Notification::getType, type)
                .eq(Notification::getBizId, bizId)
                .eq(Notification::getIsRead, false)
                .set(Notification::getIsRead, true));
        log.info("[内部通知] 按 biz 标记已读 type={} bizId={} updated={}", type, bizId, updated);
    }

    // ---------------------------------------------------------------- 管理员待办

    @Override
    public PageResult<NotificationVO> adminTodos(Long adminId, boolean onlyUnread, int page, int size) {
        long current = Math.max(page, 1);
        long pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        LambdaQueryWrapper<Notification> wrapper = new LambdaQueryWrapper<Notification>()
                .eq(Notification::getReceiverId, adminId)
                .eq(Notification::getCategory, NotificationConstants.CATEGORY_ADMIN)
                .eq(Notification::getIsDeleted, false)
                .eq(onlyUnread, Notification::getIsRead, false)
                .orderByDesc(Notification::getCreateTime)
                .orderByDesc(Notification::getId);
        Page<Notification> result = notificationMapper.selectPage(new Page<>(current, pageSize), wrapper);
        return PageResult.of(toVOs(result.getRecords()), result.getTotal(), current, pageSize);
    }

    @Override
    public AdminTodoCountVO adminTodoCount(Long adminId) {
        long total = notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getReceiverId, adminId)
                .eq(Notification::getCategory, NotificationConstants.CATEGORY_ADMIN)
                .eq(Notification::getIsDeleted, false));
        long unread = notificationMapper.selectCount(new LambdaQueryWrapper<Notification>()
                .eq(Notification::getReceiverId, adminId)
                .eq(Notification::getCategory, NotificationConstants.CATEGORY_ADMIN)
                .eq(Notification::getIsRead, false)
                .eq(Notification::getIsDeleted, false));
        return new AdminTodoCountVO(total, unread);
    }

    // ---------------------------------------------------------------- 事件触发器

    @Override
    public void onCommentReply(Comment comment) {
        try {
            if (comment == null || comment.getRootId() == null) {
                // 根评论不是回复任何人，不产生通知
                return;
            }
            Long receiverId = comment.getReplyToUserId();
            // 过滤「自己回复自己」，避免刷屏
            if (receiverId == null || Objects.equals(receiverId, comment.getUserId())) {
                return;
            }
            // 消息偏好联动（SVC-11）：对方关闭了「回复/评论通知」就静默，不生成记录
            if (!prefAllows(receiverId, "comment")) {
                log.info("[互动通知] 对方已关闭评论回复通知，跳过 receiverId={} commentId={}",
                        receiverId, comment.getId());
                return;
            }
            Notification notification = baseInteractNotification(comment, comment.getUserId());
            notification.setReceiverId(receiverId);
            notification.setType(NotificationConstants.TYPE_REPLY);
            notification.setContent(comment.getContent());
            notification.setBizId(comment.getId());
            notificationMapper.insert(notification);
            log.info("[互动通知] 回复通知 receiverId={} senderId={} commentId={}",
                    receiverId, comment.getUserId(), comment.getId());
        } catch (Exception e) {
            log.warn("[互动通知] 生成回复通知失败 commentId={}：{}", comment == null ? null : comment.getId(), e.getMessage());
        }
    }

    @Override
    public void onCommentLiked(Comment comment, Long likerUserId) {
        try {
            if (comment == null || comment.getUserId() == null) {
                return;
            }
            // 过滤「自己点赞自己」，避免刷屏
            if (Objects.equals(comment.getUserId(), likerUserId)) {
                return;
            }
            // 消息偏好联动（SVC-11）：对方关闭了「点赞通知」就静默，不生成记录
            if (!prefAllows(comment.getUserId(), "like")) {
                log.info("[互动通知] 对方已关闭点赞通知，跳过 receiverId={} commentId={}",
                        comment.getUserId(), comment.getId());
                return;
            }
            Notification notification = baseInteractNotification(comment, likerUserId);
            notification.setReceiverId(comment.getUserId());
            notification.setType(NotificationConstants.TYPE_LIKE);
            // 点赞卡片：content 快照被点赞评论原文，bizId 指向该评论
            notification.setContent(comment.getContent());
            notification.setBizId(comment.getId());
            notificationMapper.insert(notification);
            log.info("[互动通知] 点赞通知 receiverId={} likerUserId={} commentId={}",
                    comment.getUserId(), likerUserId, comment.getId());
        } catch (Exception e) {
            log.warn("[互动通知] 生成点赞通知失败 commentId={}：{}", comment == null ? null : comment.getId(), e.getMessage());
        }
    }

    @Override
    public void onCommentUnliked(Comment comment, Long likerUserId) {
        try {
            if (comment == null) {
                return;
            }
            notificationMapper.delete(new LambdaQueryWrapper<Notification>()
                    .eq(Notification::getReceiverId, comment.getUserId())
                    .eq(Notification::getSenderId, likerUserId)
                    .eq(Notification::getType, NotificationConstants.TYPE_LIKE)
                    .eq(Notification::getBizId, comment.getId()));
        } catch (Exception e) {
            log.warn("[互动通知] 撤销点赞通知失败 commentId={}：{}", comment.getId(), e.getMessage());
        }
    }

    @Override
    public void removeByComments(List<Long> commentIds) {
        try {
            if (commentIds == null || commentIds.isEmpty()) {
                return;
            }
            notificationMapper.delete(new LambdaQueryWrapper<Notification>()
                    .in(Notification::getType, COMMENT_TYPES)
                    .in(Notification::getBizId, commentIds));
        } catch (Exception e) {
            log.warn("[互动通知] 清理评论相关通知失败 size={}：{}", commentIds == null ? 0 : commentIds.size(), e.getMessage());
        }
    }

    // ---------------------------------------------------------------- 私有方法

    /** 组装互动类通知的公共字段（接收人 / 内容 / 业务ID 由调用方补充） */
    private Notification baseInteractNotification(Comment comment, Long senderId) {
        Notification notification = new Notification();
        notification.setSenderId(senderId);
        notification.setReceiverRole(NotificationConstants.ROLE_USER);
        notification.setCategory(NotificationConstants.CATEGORY_INTERACT);
        notification.setSongId(comment.getSongId());
        notification.setIsRead(false);
        return notification;
    }

    /** 实体列表转 VO 并跨服务补全发送人昵称/头像、歌曲标题（失败降级为 null） */
    private List<NotificationVO> toVOs(List<Notification> records) {
        if (records == null || records.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> senderIds = records.stream()
                .map(Notification::getSenderId).filter(Objects::nonNull).distinct().toList();
        Map<Long, UserVO> users = userGateway.profileMap(senderIds);

        List<Long> songIds = records.stream()
                .map(Notification::getSongId).filter(Objects::nonNull).distinct().toList();
        Map<Long, SongVO> songs = Map.of();
        if (!songIds.isEmpty()) {
            try {
                songs = musicGateway.songs(songIds).stream()
                        .filter(song -> song != null && song.getId() != null)
                        .collect(Collectors.toMap(SongVO::getId, s -> s, (a, b) -> a));
            } catch (Exception e) {
                // 展示型信息：曲库异常时降级为空，卡片不展示歌曲名
                log.warn("[消息中心] 补全歌曲信息失败，降级为空：{}", e.getMessage());
            }
        }

        List<NotificationVO> result = new ArrayList<>(records.size());
        for (Notification notification : records) {
            NotificationVO vo = new NotificationVO();
            vo.setId(notification.getId());
            vo.setSenderId(notification.getSenderId());
            vo.setType(notification.getType());
            vo.setCategory(notification.getCategory());
            vo.setTitle(notification.getTitle());
            vo.setContent(notification.getContent());
            vo.setBizId(notification.getBizId());
            vo.setSongId(notification.getSongId());
            vo.setIsRead(Boolean.TRUE.equals(notification.getIsRead()));
            vo.setExpireTime(notification.getExpireTime());
            vo.setIsRecalled(Boolean.TRUE.equals(notification.getIsRecalled()));
            vo.setRecallTime(notification.getRecallTime());
            vo.setCreateTime(notification.getCreateTime());

            UserVO sender = notification.getSenderId() == null ? null : users.get(notification.getSenderId());
            if (sender != null) {
                vo.setSenderNickname(sender.getNickname() != null ? sender.getNickname() : sender.getUsername());
                vo.setSenderAvatar(sender.getAvatarUrl());
            }
            SongVO song = notification.getSongId() == null ? null : songs.get(notification.getSongId());
            if (song != null) {
                vo.setSongTitle(song.getTitle());
            }
            result.add(vo);
        }
        return result;
    }
    // ---------------------------------------------------------------- 消息偏好联动（SVC-11）

    /** 单个用户是否允许接收某类消息（Feign 失败 fail-open：默认允许，绝不影响主流程） */
    private boolean prefAllows(Long userId, String pref) {
        if (userId == null) {
            return false;
        }
        List<Long> allowed = filterByPref(List.of(userId), pref);
        return !allowed.isEmpty();
    }

    /** 按偏好过滤接收人；用户服务不可用时原样放行（fail-open） */
    private List<Long> filterByPref(List<Long> userIds, String pref) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        try {
            Result<List<Long>> resp = userClient.settingsAllowed(
                    Map.of("userIds", userIds, "pref", pref));
            if (resp != null && resp.isOk() && resp.getData() != null) {
                return resp.getData();
            }
        } catch (Exception e) {
            log.warn("[消息偏好] 查询用户偏好失败，按全部允许处理 pref={} size={}", pref, userIds.size(), e);
        }
        return userIds;
    }
}
