package com.fantasy.user.service;

import com.fantasy.user.entity.SocialMessage;
import com.fantasy.user.entity.SocialSession;
import com.fantasy.user.entity.User;
import com.fantasy.user.entity.UserFollow;
import com.fantasy.user.mapper.SocialMessageMapper;
import com.fantasy.user.mapper.SocialSessionMapper;
import com.fantasy.user.mapper.SingerFollowStatMapper;
import com.fantasy.user.mapper.UserFollowMapper;
import com.fantasy.user.mapper.UserMapper;
import com.fantasy.user.service.SensitiveCheckService;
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
    private static final int CODE_NOT_MEMBER = 4024;
    private static final int MAX_CONTENT = 500;
    private static final int MAX_LIST = 50;
    private static final int MAX_SEARCH = 20;

    private final UserFollowMapper followMapper;
    private final SocialMessageMapper messageMapper;
    private final SocialSessionMapper sessionMapper;
    private final UserMapper userMapper;
    private final SingerFollowStatMapper singerFollowStatMapper;
    private final SensitiveCheckService sensitiveCheckService;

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

    /**
     * 他人主页公开社交信息：关注数 / 粉丝数 / 好友数 + 我与他的关系。
     *
     * <p>评论区点昵称查看主页时使用：不包含手机号、邮箱等隐私字段。</p>
     */
    public Map<String, Object> profileStats(Long viewerId, Long targetId) {
        if (targetId == null || userMapper.selectById(targetId) == null) {
            throw new BizException(CODE_NOT_FOUND, "用户不存在");
        }
        Map<String, Object> data = relation(viewerId, targetId);
        data.put("self", targetId.equals(viewerId));
        long followingCount = followMapper.selectCount(new LambdaQueryWrapper<UserFollow>()
                .eq(UserFollow::getUserId, targetId));
        data.put("followingCount", followingCount);
        data.put("followerCount", followMapper.selectCount(new LambdaQueryWrapper<UserFollow>()
                .eq(UserFollow::getTargetId, targetId)));
        data.put("friendCount", followMapper.countFriends(targetId));
        // 关注的歌手 + 去重后的关注总数（音乐人账号在两张表里都有，只算一次）
        int artistCount = singerFollowStatMapper.followedArtistCount(targetId);
        int artistOverlap = singerFollowStatMapper.followedArtistOverlap(targetId);
        data.put("followingArtists", artistCount);
        data.put("followingTotal", (int) followingCount + artistCount - artistOverlap);
        return data;
    }

    public List<Map<String, Object>> following(Long userId) {
        return listUsers(userId, userId, true);
    }

    public List<Map<String, Object>> followers(Long userId) {
        return listUsers(userId, userId, false);
    }

    /** 某个用户关注的人（id 可以是自己，也可以是别人主页上的「关注」） */
    public List<Map<String, Object>> followingOf(Long viewerId, Long ownerId) {
        requireUser(ownerId);
        return listUsers(viewerId, ownerId, true);
    }

    /** 某个用户的粉丝（id 可以是自己，也可以是别人主页上的「粉丝」） */
    public List<Map<String, Object>> followersOf(Long viewerId, Long ownerId) {
        requireUser(ownerId);
        return listUsers(viewerId, ownerId, false);
    }

    private void requireUser(Long userId) {
        if (userId == null || userMapper.selectById(userId) == null) {
            throw new BizException(CODE_NOT_FOUND, "用户不存在");
        }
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

    /** 汇总：关注数 / 粉丝数 / 好友数 / 未读私信 + 我的对外 ID（方便别人搜我） */
    public Map<String, Object> summary(Long userId) {
        Map<String, Object> data = new LinkedHashMap<>();
        long following = followMapper.selectCount(new LambdaQueryWrapper<UserFollow>()
                .eq(UserFollow::getUserId, userId));
        // 歌手关注是另一张表；音乐人账号两边都有，减去重复计数
        int artistCount = singerFollowStatMapper.followedArtistCount(userId);
        int artistOverlap = singerFollowStatMapper.followedArtistOverlap(userId);
        data.put("following", following);
        data.put("followingArtists", artistCount);
        data.put("followingTotal", (int) following + artistCount - artistOverlap);
        data.put("followers", followMapper.selectCount(new LambdaQueryWrapper<UserFollow>()
                .eq(UserFollow::getTargetId, userId)));
        data.put("friends", friends(userId).size());
        data.put("unread", messageMapper.countUnread(userId));
        User me = userMapper.selectById(userId);
        data.put("myUserNo", me == null ? null : me.getUserNo());
        data.put("myNickname", me == null ? null
                : (StringUtils.hasText(me.getNickname()) ? me.getNickname() : me.getUsername()));
        return data;
    }

    /* ------------------------------------------------------------ 搜人 */

    /**
     * 按「用户 ID（8 位数字）」或「用户名 / 昵称」搜人。
     *
     * <p>ID 精确匹配；用户名、昵称支持模糊匹配。最多 20 条。</p>
     *
     * <p>不排除自己：拿自己的 ID 来搜也是正常需求（核对数字、看自己的对外资料），
     * 结果里会带 self=true，前端据此打「自己」并隐藏关注 / 私信按钮。</p>
     */
    public List<Map<String, Object>> search(Long userId, String rawKeyword) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (!StringUtils.hasText(rawKeyword)) {
            return list;
        }
        // 去掉 LIKE 通配符，避免用户输入 % / _ 把整张表捞出来
        String cleaned = rawKeyword.trim().replace("%", "").replace("_", "");
        if (!StringUtils.hasText(cleaned)) {
            return list;
        }
        final String keyword = cleaned.length() > 32 ? cleaned.substring(0, 32) : cleaned;
        boolean allDigits = keyword.chars().allMatch(Character::isDigit);
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        if (allDigits) {
            // 纯数字优先按 ID 精确匹配，同时兼容纯数字用户名
            wrapper.and(w -> w.eq(User::getUserNo, keyword).or().eq(User::getUsername, keyword));
        } else {
            wrapper.and(w -> w.eq(User::getUsername, keyword)
                    .or().like(User::getUsername, keyword)
                    .or().like(User::getNickname, keyword));
        }
        wrapper.orderByAsc(User::getId).last("limit " + MAX_SEARCH);
        for (User user : userMapper.selectList(wrapper)) {
            boolean self = user.getId().equals(userId);
            Map<String, Object> card = userCard(user, !self && followMapper.countMutual(userId, user.getId()) > 0);
            card.put("following", !self && followMapper.countFollow(userId, user.getId()) > 0);
            card.put("self", self);
            card.put("signature", user.getSignature());
            list.add(card);
        }
        return list;
    }

    private List<Map<String, Object>> listUsers(Long viewerId, Long ownerId, boolean asFollowing) {
        List<UserFollow> rows = followMapper.selectList(new LambdaQueryWrapper<UserFollow>()
                .eq(asFollowing ? UserFollow::getUserId : UserFollow::getTargetId, ownerId)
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
                Map<String, Object> card = userCard(user, followMapper.countMutual(viewerId, id) > 0);
                // 列表里直接告诉前端「我有没有关注 TA」，省得再逐条查关系
                card.put("following", followMapper.countFollow(viewerId, id) > 0);
                list.add(card);
            }
        }
        return list;
    }

    private Map<String, Object> userCard(User user, boolean friend) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("userId", user.getId());
        item.put("userNo", user.getUserNo());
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
    public Map<String, Object> send(Long userId, Long toId, String content, String type) {
        if (toId == null || toId.equals(userId)) {
            throw new BizException(CODE_SELF, "不能给自己发私信");
        }
        if (!StringUtils.hasText(content)) {
            throw new BizException(CODE_CONTENT, "私信内容不能为空");
        }
        String text = content.trim();
        String msgType = normalizeMessageType(type);
        if ("IMAGE".equals(msgType)) {
            // SRS SOC-03 图片私信：content 存上传接口返回的图片 URL
            if (!text.startsWith("http://") && !text.startsWith("https://") && !text.startsWith("/uploads/")) {
                throw new BizException(CODE_CONTENT, "图片地址不合法，请重新上传");
            }
        } else if (text.length() > MAX_CONTENT) {
            throw new BizException(CODE_CONTENT, "私信内容不能超过 " + MAX_CONTENT + " 字");
        }
        if (userMapper.selectById(toId) == null) {
            throw new BizException(CODE_NOT_FOUND, "用户不存在");
        }
        // 敏感词过滤（SRS BR-08）：只检查文本，图片 URL 不参与
        if (!"IMAGE".equals(msgType)) {
            sensitiveCheckService.check(userId, "MESSAGE", text);
        }
        if (!canSendByReplyRule(userId, toId)) {
            throw new BizException(CODE_NEED_REPLY, "你们还不是好友：对方回复后才能再发一条私信（互相关注即可无限制聊天）");
        }
        SocialMessage message = new SocialMessage();
        message.setFromId(userId);
        message.setToId(toId);
        message.setContent(text);
        message.setType(msgType);
        message.setReadFlag(0);
        messageMapper.insert(message);
        // SVC-08 soc_chat_session：双向维护会话记录（最后一条 + 未读数）
        touchSession(userId, toId, message, true);
        touchSession(toId, userId, message, false);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", message.getId());
        data.put("fromId", userId);
        data.put("toId", toId);
        data.put("content", text);
        data.put("type", msgType);
        data.put("createTime", message.getCreateTime());
        return data;
    }
    /** 消息类型：TEXT / IMAGE，其它值一律拒绝 */
    private String normalizeMessageType(String type) {
        if (!StringUtils.hasText(type)) {
            return "TEXT";
        }
        String value = type.trim().toUpperCase();
        if (!"TEXT".equals(value) && !"IMAGE".equals(value)) {
            throw new BizException(CODE_CONTENT, "不支持的消息类型");
        }
        return value;
    }

    /** 显式标记与某人的会话已读（SRS SOC-03 已读接口） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> markRead(Long userId, Long peerId) {
        if (peerId == null) {
            throw new BizException(CODE_NOT_FOUND, "会话对象不能为空");
        }
        messageMapper.markRead(userId, peerId);
        SocialSession session = findSession(userId, peerId);
        if (session != null && session.getUnread() != null && session.getUnread() > 0) {
            session.setUnread(0);
            sessionMapper.updateById(session);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("peerId", peerId);
        data.put("unread", messageMapper.countUnread(userId));
        return data;
    }

    /**
     * 维护一条会话：没有就建，有就更新最后一条消息。
     *
     * @param ownerId 会话归属人
     * @param peerId  对话方
     * @param mine    true = 这条是 owner 自己发的（未读不增加），false = 收到（未读 +1）
     */
    private void touchSession(Long ownerId, Long peerId, SocialMessage message, boolean mine) {
        SocialSession session = sessionMapper.selectOne(new LambdaQueryWrapper<SocialSession>()
                .eq(SocialSession::getUserId, ownerId)
                .eq(SocialSession::getPeerId, peerId)
                .last("limit 1"));
        int unread = mine ? 0 : 1;
        String summary = message.getContent().length() > 120
                ? message.getContent().substring(0, 120) : message.getContent();
        if (session == null) {
            session = new SocialSession();
            session.setUserId(ownerId);
            session.setPeerId(peerId);
            session.setLastMessageId(message.getId());
            session.setLastContent(summary);
            session.setLastFromMe(mine ? 1 : 0);
            session.setLastTime(message.getCreateTime());
            session.setUnread(unread);
            session.setPinned(0);
            session.setMuted(0);
            sessionMapper.insert(session);
            return;
        }
        session.setLastMessageId(message.getId());
        session.setLastContent(summary);
        session.setLastFromMe(mine ? 1 : 0);
        session.setLastTime(message.getCreateTime());
        // 自己发消息视为已读该会话（对方的消息已经被看过才会回）
        session.setUnread(mine ? 0 : (session.getUnread() == null ? 0 : session.getUnread()) + 1);
        sessionMapper.updateById(session);
    }

    /** 非好友「一言规则」：好友返回 true；否则会话里最后一条不是自己发的（对方已回复或还没聊过）才允许 */
    public boolean canSendByReplyRule(Long userId, Long toId) {
        if (followMapper.countMutual(userId, toId) > 0) {
            return true;
        }
        SocialMessage last = messageMapper.lastMessage(userId, toId);
        return last == null || !last.getFromId().equals(userId);
    }

    /** 会话消息（读取即把自己收到的标为已读，并清零会话未读） */
    @Transactional(rollbackFor = Exception.class)
    public List<SocialMessage> conversation(Long userId, Long peerId) {
        messageMapper.markRead(userId, peerId);
        SocialSession session = findSession(userId, peerId);
        if (session != null && session.getUnread() != null && session.getUnread() > 0) {
            session.setUnread(0);
            sessionMapper.updateById(session);
        }
        return messageMapper.selectList(new LambdaQueryWrapper<SocialMessage>()
                .and(w -> w.eq(SocialMessage::getFromId, userId).eq(SocialMessage::getToId, peerId))
                .or(w -> w.eq(SocialMessage::getFromId, peerId).eq(SocialMessage::getToId, userId))
                .orderByAsc(SocialMessage::getId)
                .last("limit 200"));
    }

    /** 会话列表（SVC-08：读会话表，含未读/置顶/免打扰；老数据首次访问时自动回填） */
    public List<Map<String, Object>> sessions(Long userId) {
        List<SocialSession> rows = sessionMapper.listSessions(userId, MAX_LIST);
        if (rows.isEmpty()) {
            backfillSessions(userId);
            rows = sessionMapper.listSessions(userId, MAX_LIST);
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (SocialSession session : rows) {
            User peer = userMapper.selectById(session.getPeerId());
            if (peer == null) {
                continue;
            }
            Map<String, Object> item = userCard(peer, followMapper.countMutual(userId, peer.getId()) > 0);
            item.put("lastContent", session.getLastContent());
            item.put("lastFromMe", session.getLastFromMe() != null && session.getLastFromMe() == 1);
            item.put("lastTime", session.getLastTime());
            item.put("unread", session.getUnread());
            item.put("pinned", session.getPinned() != null && session.getPinned() == 1);
            item.put("muted", session.getMuted() != null && session.getMuted() == 1);
            list.add(item);
        }
        return list;
    }

    /** 置顶 / 取消置顶 */
    public Map<String, Object> pinSession(Long userId, Long peerId, boolean pinned) {
        SocialSession session = requireSession(userId, peerId);
        session.setPinned(pinned ? 1 : 0);
        sessionMapper.updateById(session);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("peerId", peerId);
        data.put("pinned", pinned);
        return data;
    }

    /** 免打扰 / 取消免打扰 */
    public Map<String, Object> muteSession(Long userId, Long peerId, boolean muted) {
        SocialSession session = requireSession(userId, peerId);
        session.setMuted(muted ? 1 : 0);
        sessionMapper.updateById(session);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("peerId", peerId);
        data.put("muted", muted);
        return data;
    }

    /** 未读总数（会话表，比逐条扫消息快） */
    public int sessionUnread(Long userId) {
        return sessionMapper.sumUnread(userId);
    }

    private SocialSession findSession(Long userId, Long peerId) {
        return sessionMapper.selectOne(new LambdaQueryWrapper<SocialSession>()
                .eq(SocialSession::getUserId, userId)
                .eq(SocialSession::getPeerId, peerId)
                .last("limit 1"));
    }

    private SocialSession requireSession(Long userId, Long peerId) {
        SocialSession session = findSession(userId, peerId);
        if (session == null) {
            throw new BizException(CODE_NOT_MEMBER, "会话不存在，先给对方发条消息吧");
        }
        return session;
    }

    /** 老数据回填：按历史私信补出会话记录（只补缺的，不覆盖已有置顶/免打扰） */
    private void backfillSessions(Long userId) {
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
        for (Map.Entry<Long, SocialMessage> entry : latest.entrySet()) {
            if (findSession(userId, entry.getKey()) != null) {
                continue;
            }
            SocialMessage m = entry.getValue();
            SocialSession session = new SocialSession();
            session.setUserId(userId);
            session.setPeerId(entry.getKey());
            session.setLastMessageId(m.getId());
            session.setLastContent(m.getContent() != null && m.getContent().length() > 120
                    ? m.getContent().substring(0, 120) : m.getContent());
            session.setLastFromMe(m.getFromId().equals(userId) ? 1 : 0);
            session.setLastTime(m.getCreateTime());
            long unread = messageMapper.selectCount(new LambdaQueryWrapper<SocialMessage>()
                    .eq(SocialMessage::getFromId, entry.getKey())
                    .eq(SocialMessage::getToId, userId)
                    .eq(SocialMessage::getReadFlag, 0));
            session.setUnread((int) unread);
            session.setPinned(0);
            session.setMuted(0);
            sessionMapper.insert(session);
        }
        log.info("[私信会话] 已为 userId={} 回填 {} 条会话", userId, latest.size());
    }

    /** 会话列表：每个对话最后一条 + 未读数（旧实现，保留给内部兼容） */
    public List<Map<String, Object>> conversations(Long userId) {
        return sessions(userId);
    }

    public int unread(Long userId) {
        return messageMapper.countUnread(userId);
    }
}
