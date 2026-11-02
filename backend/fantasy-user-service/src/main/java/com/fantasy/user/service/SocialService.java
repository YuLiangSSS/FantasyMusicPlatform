package com.fantasy.user.service;

import com.fantasy.user.entity.SocialMessage;
import com.fantasy.user.entity.User;
import com.fantasy.user.entity.UserFollow;
import com.fantasy.user.mapper.SocialMessageMapper;
import com.fantasy.user.mapper.UserFollowMapper;
import com.fantasy.user.mapper.UserMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 关注 / 好友 / 私信。
 *
 * <p>规则：互相关注即好友，好友私信无限制；非好友只能「发一条，等对方回复后才能再发」。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SocialService {

    private static final int CODE_SELF = 4020;
    private static final int CODE_NOT_FOUND = 4021;
    private static final int CODE_NEED_REPLY = 4022;
    private static final int CODE_CONTENT = 4023;
    private static final int MAX_CONTENT = 500;
    private static final int MAX_LIST = 50;

    private final UserFollowMapper followMapper;
    private final SocialMessageMapper messageMapper;
    private final UserMapper userMapper;

    /* ------------------------------------------------------------ 关注 */

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> follow(Long userId, Long targetId) {
        if (targetId == null || targetId.equals(userId)) {
            throw new BizException(CODE_SELF, "不能关注自己");
        }
        if (userMapper.selectById(targetId) == null) {
            throw new BizException(CODE_NOT_FOUND, "用户不存在");
        }
        if (followMapper.countFollow(userId, targetId) == 0) {
            UserFollow follow = new UserFollow();
            follow.setUserId(userId);
            follow.setTargetId(targetId);
            followMapper.insert(follow);
            log.info("[关注] {} -> {}", userId, targetId);
        }
        return relation(userId, targetId);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> unfollow(Long userId, Long targetId) {
        followMapper.deleteFollow(userId, targetId);
        log.info("[取关] {} -> {}", userId, targetId);
        return relation(userId, targetId);
    }

    /** 我与某人的关系：是否已关注、是否好友、能否发私信 */
    public Map<String, Object> relation(Long userId, Long targetId) {
        boolean following = followMapper.countFollow(userId, targetId) > 0;
        boolean followedBy = followMapper.countFollow(targetId, userId) > 0;
        boolean friend = following && followedBy;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", targetId);
        data.put("following", following);
        data.put("followedBy", followedBy);
        data.put("friend", friend);
        data.put("canMessage", friend || canSendByReplyRule(userId, targetId));
        return data;
    }

    public List<Map<String, Object>> following(Long userId) {
        return listUsers(userId, true);
    }

    public List<Map<String, Object>> followers(Long userId) {
        return listUsers(userId, false);
    }

    /** 好友 = 互相关注 */
    public List<Map<String, Object>> friends(Long userId) {
        List<UserFollow> mine = followMapper.selectList(new LambdaQueryWrapper<UserFollow>()
                .eq(UserFollow::getUserId, userId).last("limit " + MAX_LIST));
        List<Map<String, Object>> list = new ArrayList<>();
        for (UserFollow f : mine) {
            if (followMapper.countFollow(f.getTargetId(), userId) > 0) {
                User user = userMapper.selectById(f.getTargetId());
                if (user != null) {
                    list.add(userCard(user, true));
                }
            }
        }
        return list;
    }

    /** 汇总：关注数 / 粉丝数 / 好友数 / 未读私信 */
    public Map<String, Object> summary(Long userId) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("following", followMapper.selectCount(new LambdaQueryWrapper<UserFollow>()
                .eq(UserFollow::getUserId, userId)));
        data.put("followers", followMapper.selectCount(new LambdaQueryWrapper<UserFollow>()
                .eq(UserFollow::getTargetId, userId)));
        data.put("friends", friends(userId).size());
        data.put("unread", messageMapper.countUnread(userId));
        return data;
    }

    private List<Map<String, Object>> listUsers(Long userId, boolean asFollowing) {
        List<UserFollow> rows = followMapper.selectList(new LambdaQueryWrapper<UserFollow>()
                .eq(asFollowing ? UserFollow::getUserId : UserFollow::getTargetId, userId)
                .orderByDesc(UserFollow::getId)
                .last("limit " + MAX_LIST));
        Set<Long> ids = new LinkedHashSet<>();
        for (UserFollow row : rows) {
            ids.add(asFollowing ? row.getTargetId() : row.getUserId());
        }
        List<Map<String, Object>> list = new ArrayList<>();
        if (ids.isEmpty()) {
            return list;
        }
        Map<Long, User> users = new LinkedHashMap<>();
        for (User user : userMapper.selectBatchIds(ids)) {
            users.put(user.getId(), user);
        }
        for (Long id : ids) {
            User user = users.get(id);
            if (user != null) {
                list.add(userCard(user, followMapper.countMutual(userId, id) > 0));
            }
        }
        return list;
    }

    private Map<String, Object> userCard(User user, boolean friend) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("userId", user.getId());
        item.put("username", user.getUsername());
        item.put("nickname", StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername());
        item.put("avatar", user.getAvatarUrl());
        item.put("vipType", user.getVipType());
        item.put("friend", friend);
        return item;
    }

    /* ------------------------------------------------------------ 私信 */

    /**
     * 发私信。
     *
     * <p>好友（互关）无限制；非好友只在「对方已回复」或「还没聊过」时允许发一条，
     * 发完就必须等对方回复，否则拒绝。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> send(Long userId, Long toId, String content) {
        if (toId == null || toId.equals(userId)) {
            throw new BizException(CODE_SELF, "不能给自己发私信");
        }
        if (!StringUtils.hasText(content)) {
            throw new BizException(CODE_CONTENT, "私信内容不能为空");
        }
        String text = content.trim();
        if (text.length() > MAX_CONTENT) {
            throw new BizException(CODE_CONTENT, "私信内容不能超过 " + MAX_CONTENT + " 字");
        }
        if (userMapper.selectById(toId) == null) {
            throw new BizException(CODE_NOT_FOUND, "用户不存在");
        }
        if (!canSendByReplyRule(userId, toId)) {
            throw new BizException(CODE_NEED_REPLY, "你们还不是好友：对方回复后才能再发一条私信（互相关注即可无限制聊天）");
        }
        SocialMessage message = new SocialMessage();
        message.setFromId(userId);
        message.setToId(toId);
        message.setContent(text);
        message.setReadFlag(0);
        messageMapper.insert(message);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", message.getId());
        data.put("fromId", userId);
        data.put("toId", toId);
        data.put("content", text);
        data.put("createTime", message.getCreateTime());
        return data;
    }

    /** 非好友「一言规则」：好友返回 true；否则会话里最后一条不是自己发的（对方已回复或还没聊过）才允许 */
    public boolean canSendByReplyRule(Long userId, Long toId) {
        if (followMapper.countMutual(userId, toId) > 0) {
            return true;
        }
        SocialMessage last = messageMapper.lastMessage(userId, toId);
        return last == null || !last.getFromId().equals(userId);
    }

    /** 会话消息（读取即把自己收到的标为已读） */
    @Transactional(rollbackFor = Exception.class)
    public List<SocialMessage> conversation(Long userId, Long peerId) {
        messageMapper.markRead(userId, peerId);
        return messageMapper.selectList(new LambdaQueryWrapper<SocialMessage>()
                .and(w -> w.eq(SocialMessage::getFromId, userId).eq(SocialMessage::getToId, peerId))
                .or(w -> w.eq(SocialMessage::getFromId, peerId).eq(SocialMessage::getToId, userId))
                .orderByAsc(SocialMessage::getId)
                .last("limit 200"));
    }

    /** 会话列表：每个对话最后一条 + 未读数 */
    public List<Map<String, Object>> conversations(Long userId) {
        List<SocialMessage> all = messageMapper.selectList(new LambdaQueryWrapper<SocialMessage>()
                .and(w -> w.eq(SocialMessage::getFromId, userId))
                .or(w -> w.eq(SocialMessage::getToId, userId))
                .orderByDesc(SocialMessage::getId)
                .last("limit 200"));
        Map<Long, SocialMessage> latest = new LinkedHashMap<>();
        for (SocialMessage m : all) {
            Long peer = m.getFromId().equals(userId) ? m.getToId() : m.getFromId();
            latest.putIfAbsent(peer, m);
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<Long, SocialMessage> entry : latest.entrySet()) {
            User peer = userMapper.selectById(entry.getKey());
            if (peer == null) {
                continue;
            }
            SocialMessage m = entry.getValue();
            Map<String, Object> item = userCard(peer, followMapper.countMutual(userId, peer.getId()) > 0);
            item.put("lastContent", m.getContent());
            item.put("lastFromMe", m.getFromId().equals(userId));
            item.put("lastTime", m.getCreateTime());
            long unread = messageMapper.selectCount(new LambdaQueryWrapper<SocialMessage>()
                    .eq(SocialMessage::getFromId, peer.getId())
                    .eq(SocialMessage::getToId, userId)
                    .eq(SocialMessage::getReadFlag, 0));
            item.put("unread", unread);
            list.add(item);
        }
        return list;
    }

    public int unread(Long userId) {
        return messageMapper.countUnread(userId);
    }
}
