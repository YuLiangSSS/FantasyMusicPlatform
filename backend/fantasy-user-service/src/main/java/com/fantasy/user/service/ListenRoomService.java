package com.fantasy.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.NotificationInternalRequest;
import com.fantasy.user.client.NotificationInternalGateway;
import com.fantasy.user.entity.ListenRoom;
import com.fantasy.user.entity.ListenRoomEvent;
import com.fantasy.user.entity.ListenRoomMember;
import com.fantasy.user.entity.User;
import com.fantasy.user.mapper.ListenRoomEventMapper;
import com.fantasy.user.mapper.ListenRoomMapper;
import com.fantasy.user.mapper.ListenRoomMemberMapper;
import com.fantasy.user.mapper.UserFollowMapper;
import com.fantasy.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一起听歌房间：创建房间、邀请好友、好友加入提示、播放状态同步。
 *
 * <p>项目还没有 WebSocket，房间内的同步用「房间页每 2.5 秒轮询 state」实现：
 * 房主负责换歌 / 播放暂停 / 每 5 秒上报进度，成员按 position_sec + 时间差对齐进度。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ListenRoomService {

    private static final int CODE_NOT_FOUND = 4030;
    private static final int CODE_FULL = 4031;
    private static final int CODE_CLOSED = 4032;
    private static final int CODE_FORBIDDEN = 4033;
    private static final int CODE_NOT_FRIEND = 4034;
    private static final int CODE_NOT_MEMBER = 4035;

    /** 房间人数上限 */
    private static final int MAX_MEMBERS = 50;
    /** 弹幕最长字数与最小发送间隔（秒），防刷屏 */
    private static final int DANMAKU_MAX_LENGTH = 60;
    private static final int DANMAKU_INTERVAL_SEC = 2;
    /** 一次最多带回的事件条数 */
    private static final int MAX_EVENTS = 30;
    /** 心跳超时（分钟）：超过这个时间没轮询就当作离开了 */
    private static final int ACTIVE_TIMEOUT_MINUTES = 5;

    /** 房间空闲自动关闭：30 分钟没有任何同步视为无人（SRS REC-01） */
    private static final int IDLE_CLOSE_MINUTES = 30;
    private static final int ROOM_NO_BASE = 100_000;
    private static final int ROOM_NO_BOUND = 900_000;
    private static final int ROOM_NO_MAX_RETRY = 20;

    private static final String TYPE_LISTEN_INVITE = "listen_invite";
    private static final String CATEGORY_INTERACT = "interact";

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ListenRoomMapper roomMapper;
    private final ListenRoomMemberMapper memberMapper;
    private final ListenRoomEventMapper eventMapper;
    private final com.fantasy.user.ws.ListenRoomWsHandler wsHandler;
    private final UserMapper userMapper;
    private final UserFollowMapper followMapper;
    private final NotificationInternalGateway notificationGateway;

    /* ------------------------------------------------------------ 房间生命周期 */

    /**
     * 创建房间：房主自动成为第一个成员。
     *
     * <p>房间号对每个房主是<b>固定</b>的：第一次创建时随机分配，之后换房间名、重新开房都用同一个号，
     * 好友可以长期记住这个号。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Long userId, String rawTitle, Long songId) {
        String title = StringUtils.hasText(rawTitle) ? trim(rawTitle, 40) : defaultTitle(userId);
        LocalDateTime now = LocalDateTime.now();
        ListenRoom room = latestOwnedRoom(userId);
        if (room == null) {
            room = new ListenRoom();
            room.setRoomNo(generateRoomNo());
            room.setOwnerId(userId);
            room.setTitle(title);
            room.setSongId(songId);
            room.setPlaying(0);
            room.setPositionSec(0);
            room.setStateTime(now);
            room.setStatus("OPEN");
            room.setMemberLimit(MAX_MEMBERS);
            roomMapper.insert(room);
        } else {
            // 复用同一个房间号：只重置房间名、歌曲与播放状态（历史数据里若有多条进行中的房间也会被关掉）
            room.setTitle(title);
            room.setSongId(songId);
            room.setPlaying(0);
            room.setPositionSec(0);
            room.setStateTime(now);
            room.setStatus("OPEN");
            roomMapper.updateById(room);
        }
        closeOtherOwnedRooms(userId, room.getId());
        // 新一次开房从干净状态开始：旧成员和旧动态都清掉
        memberMapper.delete(new LambdaQueryWrapper<ListenRoomMember>()
                .eq(ListenRoomMember::getRoomId, room.getId()));
        eventMapper.delete(new LambdaQueryWrapper<ListenRoomEvent>()
                .eq(ListenRoomEvent::getRoomId, room.getId()));
        ListenRoomMember ownerMember = new ListenRoomMember();
        ownerMember.setRoomId(room.getId());
        ownerMember.setUserId(userId);
        ownerMember.setJoinTime(now);
        ownerMember.setLastActiveTime(now);
        memberMapper.insert(ownerMember);
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_JOIN, displayName(userId) + " 创建了房间");
        log.info("[一起听歌] 创建/重开房间 id={} roomNo={} owner={}", room.getId(), room.getRoomNo(), userId);
        pushRefresh(room.getRoomNo(), "state");
        return state(userId, room.getRoomNo(), null);
    }

    /** 我的固定房间号（没开过房间时返回 null），用于创建面板提示「下次还是这个号」 */
    public Map<String, Object> mine(Long userId) {
        ListenRoom room = latestOwnedRoom(userId);
        if (room == null) {
            return null;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("roomNo", room.getRoomNo());
        data.put("title", room.getTitle());
        data.put("status", room.getStatus());
        return data;
    }

    /** 房主改房间名（房间号不变） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> rename(Long userId, String roomNo, String rawTitle) {
        if (!StringUtils.hasText(rawTitle)) {
            throw new BizException(CODE_FORBIDDEN, "房间名不能为空");
        }
        ListenRoom room = requireOwner(userId, roomNo);
        room.setTitle(trim(rawTitle, 40));
        roomMapper.updateById(room);
        pushRefresh(room.getRoomNo(), "state");
        return state(userId, room.getRoomNo(), null);
    }


    /** 我当前所在的房间（没有则返回 null，前端据此显示创建/加入面板） */
    public Map<String, Object> current(Long userId) {
        ListenRoomMember member = memberMapper.selectOne(new LambdaQueryWrapper<ListenRoomMember>()
                .eq(ListenRoomMember::getUserId, userId)
                .orderByDesc(ListenRoomMember::getId)
                .last("limit 1"));
        if (member == null) {
            return null;
        }
        ListenRoom room = roomMapper.selectById(member.getRoomId());
        if (room == null || !"OPEN".equals(room.getStatus())) {
            memberMapper.deleteById(member.getId());
            return null;
        }
        pushRefresh(room.getRoomNo(), "state");
        return state(userId, room.getRoomNo(), null);
    }

    /** 加入房间（按房间号） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> join(Long userId, String roomNo) {
        ListenRoom room = requireRoom(roomNo);
        if (!"OPEN".equals(room.getStatus())) {
            throw new BizException(CODE_CLOSED, "房间已关闭，让好友重新开一个吧");
        }
        ListenRoomMember exists = findMember(room.getId(), userId);
        if (exists != null) {
            touch(exists);
            pushRefresh(room.getRoomNo(), "state");
        return state(userId, room.getRoomNo(), null);
        }
        leaveOtherRooms(userId, room.getId());
        long count = memberMapper.selectCount(new LambdaQueryWrapper<ListenRoomMember>()
                .eq(ListenRoomMember::getRoomId, room.getId()));
        int limit = roomLimit(room);
        if (count >= limit) {
            throw new BizException(CODE_FULL, "房间人数已满（最多 " + limit + " 人）");
        }
        ListenRoomMember member = new ListenRoomMember();
        member.setRoomId(room.getId());
        member.setUserId(userId);
        LocalDateTime now = LocalDateTime.now();
        member.setJoinTime(now);
        member.setLastActiveTime(now);
        memberMapper.insert(member);
        // 「好友进来的时候有提示」：写一条 JOIN 事件，房间内其他人轮询到就会弹提示
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_JOIN, displayName(userId) + " 加入了房间");
        log.info("[一起听歌] {} 加入房间 roomNo={}", userId, room.getRoomNo());
        pushRefresh(room.getRoomNo(), "state");
        return state(userId, room.getRoomNo(), null);
    }

    /** 退出房间（房主退出等于关闭房间） */
    @Transactional(rollbackFor = Exception.class)
    public void leave(Long userId, String roomNo) {
        ListenRoom room = requireRoom(roomNo);
        if (room.getOwnerId().equals(userId)) {
            close(userId, roomNo);
            return;
        }
        ListenRoomMember member = findMember(room.getId(), userId);
        if (member != null) {
            memberMapper.deleteById(member.getId());
            insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_LEAVE, displayName(userId) + " 离开了房间");
        }
    }

    /**
     * 房间列表（发现房间）：只返回进行中、还有人在的房间，按最近活跃排序。
     * 前端「一起听歌」页在没有加入房间时展示，可直接加入。
     */
    public List<Map<String, Object>> listOpenRooms(Long userId, Integer limit) {
        int size = limit == null || limit < 1 ? 20 : Math.min(limit, 50);
        List<ListenRoom> rooms = roomMapper.selectList(new LambdaQueryWrapper<ListenRoom>()
                .eq(ListenRoom::getStatus, "OPEN")
                .orderByDesc(ListenRoom::getUpdateTime)
                .last("limit " + size));
        List<Map<String, Object>> list = new ArrayList<>();
        for (ListenRoom room : rooms) {
            long count = memberMapper.selectCount(new LambdaQueryWrapper<ListenRoomMember>()
                    .eq(ListenRoomMember::getRoomId, room.getId()));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("roomNo", room.getRoomNo());
            item.put("title", room.getTitle());
            item.put("ownerId", room.getOwnerId());
            item.put("ownerName", displayName(room.getOwnerId()));
            item.put("songId", room.getSongId());
            item.put("playing", room.getPlaying() != null && room.getPlaying() == 1);
            item.put("memberCount", count);
            item.put("memberLimit", roomLimit(room));
            item.put("isMine", room.getOwnerId().equals(userId));
            item.put("createTime", room.getCreateTime() == null ? null : room.getCreateTime().format(TIME_FMT));
            list.add(item);
        }
        return list;
    }

    /** 房主踢人（不能踢自己；被踢者下次轮询会收到「不在房间」并被前端提示） */
    @Transactional(rollbackFor = Exception.class)
    public void kick(Long userId, String roomNo, Long targetId) {
        ListenRoom room = requireOwner(userId, roomNo);
        if (targetId == null || targetId.equals(userId) || targetId.equals(room.getOwnerId())) {
            throw new BizException(CODE_FORBIDDEN, "不能把房主移出房间");
        }
        ListenRoomMember member = findMember(room.getId(), targetId);
        if (member == null) {
            throw new BizException(CODE_NOT_MEMBER, "该用户不在房间里");
        }
        memberMapper.deleteById(member.getId());
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_KICK, displayName(targetId) + " 被房主移出了房间");
        log.info("[一起听歌] 房主 {} 踢出 {} roomNo={}", userId, targetId, room.getRoomNo());
    }

    /** 转让房主：新房主必须是房间里的人 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> transfer(Long userId, String roomNo, Long targetId) {
        ListenRoom room = requireOwner(userId, roomNo);
        if (targetId == null || targetId.equals(userId)) {
            throw new BizException(CODE_FORBIDDEN, "不能把房主转让给自己");
        }
        ListenRoomMember member = findMember(room.getId(), targetId);
        if (member == null) {
            throw new BizException(CODE_NOT_MEMBER, "只能转让给房间里的成员");
        }
        room.setOwnerId(targetId);
        roomMapper.updateById(room);
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_TRANSFER,
                displayName(userId) + " 把房主转让给了 " + displayName(targetId));
        log.info("[一起听歌] 转让房主 roomNo={} {} -> {}", room.getRoomNo(), userId, targetId);
        pushRefresh(room.getRoomNo(), "state");
        return state(userId, room.getRoomNo(), null);
    }

    /** 房主调整房间人数上限（2~12）与房间名 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateConfig(Long userId, String roomNo, Integer memberLimit) {
        ListenRoom room = requireOwner(userId, roomNo);
        if (memberLimit == null || memberLimit < 2 || memberLimit > MAX_MEMBERS) {
            throw new BizException(CODE_FORBIDDEN, "人数上限只能是 2 ~ " + MAX_MEMBERS + " 人");
        }
        long count = memberMapper.selectCount(new LambdaQueryWrapper<ListenRoomMember>()
                .eq(ListenRoomMember::getRoomId, room.getId()));
        if (memberLimit < count) {
            throw new BizException(CODE_FORBIDDEN, "房间里现在有 " + count + " 人，上限不能低于这个数");
        }
        room.setMemberLimit(memberLimit);
        roomMapper.updateById(room);
        pushRefresh(room.getRoomNo(), "state");
        return state(userId, room.getRoomNo(), null);
    }

    /** 房间人数上限（老数据没有该字段时回落到默认值） */
    private int roomLimit(ListenRoom room) {
        return room.getMemberLimit() == null ? MAX_MEMBERS : room.getMemberLimit();
    }

    /**
     * 空闲房间自动关闭（SRS REC-01）：30 分钟内没有任何同步的房间视为无人，直接关房并清空成员。
     */
    @Transactional(rollbackFor = Exception.class)
    public int autoCloseIdleRooms() {
        LocalDateTime threshold = LocalDateTime.now().minusMinutes(IDLE_CLOSE_MINUTES);
        List<ListenRoom> idleRooms = roomMapper.selectList(new LambdaQueryWrapper<ListenRoom>()
                .eq(ListenRoom::getStatus, "OPEN")
                .lt(ListenRoom::getStateTime, threshold));
        if (idleRooms.isEmpty()) {
            return 0;
        }
        int closed = 0;
        for (ListenRoom room : idleRooms) {
            room.setStatus("CLOSED");
            room.setPlaying(0);
            room.setStateTime(LocalDateTime.now());
            roomMapper.updateById(room);
            memberMapper.delete(new LambdaQueryWrapper<ListenRoomMember>()
                    .eq(ListenRoomMember::getRoomId, room.getId()));
            insertEvent(room.getId(), room.getOwnerId(), ListenRoomEvent.ACTION_CLOSE,
                    "房间超过 " + IDLE_CLOSE_MINUTES + " 分钟无人同步，已自动关闭");
            closed++;
            log.info("[一起听] 空闲自动关闭 roomNo={}", room.getRoomNo());
        }
        return closed;
    }

    /** 绑定歌单（房主）：songIds 由前端从歌单详情带入，服务端只做顺序与状态维护 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> bindPlaylist(Long userId, String roomNo, Long playlistId, String title, List<Long> songIds) {
        ListenRoom room = requireOwner(userId, roomNo);
        if (songIds == null || songIds.isEmpty()) {
            throw new BizException(CODE_NOT_FOUND, "歌单里还没有歌曲");
        }
        List<Long> clean = songIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (clean.isEmpty()) {
            throw new BizException(CODE_NOT_FOUND, "歌单里还没有歌曲");
        }
        room.setPlaylistId(playlistId);
        room.setPlaylistTitle(trim(title, 40));
        room.setPlaylistSongIds(clean.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")));
        room.setPlaylistIndex(0);
        room.setSongId(clean.get(0));
        room.setPlaying(1);
        room.setPositionSec(0);
        room.setStateTime(LocalDateTime.now());
        roomMapper.updateById(room);
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_SONG,
                displayName(userId) + " 绑定了歌单《" + trim(title, 20) + "》，从第 1 首开始");
        pushRefresh(room.getRoomNo(), "playlist");
        return state(userId, room.getRoomNo(), null);
    }

    /** 歌单下一首（房主或歌单模式自动切歌时调用） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> nextPlaylistSong(Long userId, String roomNo) {
        ListenRoom room = requireOwner(userId, roomNo);
        List<Long> ids = parsePlaylistIds(room.getPlaylistSongIds());
        if (ids.isEmpty()) {
            throw new BizException(CODE_NOT_FOUND, "当前房间没有绑定歌单");
        }
        int index = (room.getPlaylistIndex() == null ? 0 : room.getPlaylistIndex());
        int next = (index + 1) % ids.size();
        room.setPlaylistIndex(next);
        room.setSongId(ids.get(next));
        room.setPlaying(1);
        room.setPositionSec(0);
        room.setStateTime(LocalDateTime.now());
        roomMapper.updateById(room);
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_SONG,
                displayName(userId) + " 切到歌单第 " + (next + 1) + " 首");
        pushRefresh(room.getRoomNo(), "playlist-next");
        return state(userId, room.getRoomNo(), null);
    }

    /** 解除歌单绑定，回到单曲模式 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> unbindPlaylist(Long userId, String roomNo) {
        ListenRoom room = requireOwner(userId, roomNo);
        room.setPlaylistId(null);
        room.setPlaylistTitle(null);
        room.setPlaylistSongIds(null);
        room.setPlaylistIndex(0);
        room.setStateTime(LocalDateTime.now());
        roomMapper.updateById(room);
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_SONG, displayName(userId) + " 取消了歌单播放");
        pushRefresh(room.getRoomNo(), "playlist-off");
        return state(userId, room.getRoomNo(), null);
    }

    private int playlistSize(ListenRoom room) {
        return parsePlaylistIds(room.getPlaylistSongIds()).size();
    }

    private List<Long> parsePlaylistIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<Long> ids = new java.util.ArrayList<>();
        for (String part : raw.split(",")) {
            try {
                ids.add(Long.parseLong(part.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return ids;
    }
    /** 状态变化通知房间内所有 WebSocket 连接（前端收到后刷新一次状态；WS 不可用时仍靠轮询） */
    private void pushRefresh(String roomNo, String reason) {
        try {
            wsHandler.broadcast(roomNo, java.util.Map.of("type", "refresh", "roomNo", roomNo, "reason", reason));
        } catch (Exception e) {
            log.debug("[一起听WS] 广播失败 roomNo={}：{}", roomNo, e.getMessage());
        }
    }
    /** WebSocket 握手用：校验房间存在（不存在直接拒绝连接） */
    public ListenRoom requireRoomForWs(String roomNo) {
        return requireRoom(roomNo);
    }

    /** 房主关闭房间 */
    @Transactional(rollbackFor = Exception.class)
    public void close(Long userId, String roomNo) {
        ListenRoom room = requireRoom(roomNo);
        if (!room.getOwnerId().equals(userId)) {
            throw new BizException(CODE_FORBIDDEN, "只有房主可以关闭房间");
        }
        room.setStatus("CLOSED");
        room.setPlaying(0);
        room.setStateTime(LocalDateTime.now());
        roomMapper.updateById(room);
        memberMapper.delete(new LambdaQueryWrapper<ListenRoomMember>()
                .eq(ListenRoomMember::getRoomId, room.getId()));
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_CLOSE, "房间已关闭");
        log.info("[一起听歌] 关闭房间 roomNo={}", room.getRoomNo());
    }

    /* ------------------------------------------------------------ 同步与邀请 */

    /** 换歌（房主）：新歌从头开始，默认自动播放 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> changeSong(Long userId, String roomNo, Long songId, String songTitle) {
        ListenRoom room = requireOwner(userId, roomNo);
        if (songId == null) {
            throw new BizException(CODE_NOT_FOUND, "请选择要一起听的歌曲");
        }
        room.setSongId(songId);
        room.setPlaying(1);
        room.setPositionSec(0);
        room.setStateTime(LocalDateTime.now());
        roomMapper.updateById(room);
        String name = displayName(userId);
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_SONG,
                StringUtils.hasText(songTitle) ? name + " 切到了《" + trim(songTitle, 30) + "》" : name + " 换了一首歌");
        pushRefresh(room.getRoomNo(), "state");
        return state(userId, room.getRoomNo(), null);
    }

    /** 播放状态同步（房主）：每 5 秒或播放/暂停时调用 */
    @Transactional(rollbackFor = Exception.class)
    public void sync(Long userId, String roomNo, Boolean playing, Integer positionSec, Long songId) {
        ListenRoom room = requireOwner(userId, roomNo);
        if (songId != null && !songId.equals(room.getSongId())) {
            room.setSongId(songId);
            room.setPositionSec(0);
        } else if (positionSec != null) {
            room.setPositionSec(Math.max(0, positionSec));
        }
        if (playing != null) {
            room.setPlaying(playing ? 1 : 0);
        }
        room.setStateTime(LocalDateTime.now());
        roomMapper.updateById(room);
    }

    /** 房间状态（成员轮询这里拿成员、事件和实时进度） */
    public Map<String, Object> state(Long userId, String roomNo, Long sinceEventId) {
        ListenRoom room = requireRoom(roomNo);
        ListenRoomMember me = findMember(room.getId(), userId);
        if (me == null && !room.getOwnerId().equals(userId)) {
            throw new BizException(CODE_NOT_MEMBER, "你不在这个房间里");
        }
        reapIdleMembers(room.getId());
        if (me != null) {
            touch(me);
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("roomNo", room.getRoomNo());
        data.put("title", room.getTitle());
        data.put("myUserId", userId);
        data.put("ownerId", room.getOwnerId());
        data.put("ownerName", displayName(room.getOwnerId()));
        data.put("songId", room.getSongId());
        data.put("playing", room.getPlaying() != null && room.getPlaying() == 1);
        data.put("positionSec", room.getPositionSec());
        data.put("elapsedSec", elapsedSec(room));
        data.put("stateTime", room.getStateTime() == null ? null : room.getStateTime().format(TIME_FMT));
        data.put("status", room.getStatus());
        data.put("isOwner", room.getOwnerId().equals(userId));
        data.put("memberLimit", roomLimit(room));
        data.put("members", members(room));
        data.put("playlistId", room.getPlaylistId());
        data.put("playlistTitle", room.getPlaylistTitle());
        data.put("playlistSize", playlistSize(room));
        data.put("playlistIndex", room.getPlaylistIndex() == null ? 0 : room.getPlaylistIndex());
        data.put("events", events(room.getId(), sinceEventId));
        return data;
    }

    /** 邀请好友一起听（仅好友可邀请：互相关注） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> invite(Long userId, String roomNo, Long targetId) {
        ListenRoom room = requireRoom(roomNo);
        if (findMember(room.getId(), userId) == null) {
            throw new BizException(CODE_NOT_MEMBER, "你不在这个房间里");
        }
        if (targetId == null || targetId.equals(userId)) {
            throw new BizException(CODE_FORBIDDEN, "不能邀请自己");
        }
        User target = userMapper.selectById(targetId);
        if (target == null) {
            throw new BizException(CODE_NOT_FOUND, "用户不存在");
        }
        if (followMapper.countMutual(userId, targetId) == 0) {
            throw new BizException(CODE_NOT_FRIEND, "只能邀请互相关注的好友");
        }
        if (findMember(room.getId(), targetId) != null) {
            throw new BizException(CODE_FORBIDDEN, "对方已经在房间里了");
        }
        String inviter = displayName(userId);
        insertEvent(room.getId(), userId, ListenRoomEvent.ACTION_INVITE,
                inviter + " 邀请了 " + displayName(targetId));

        NotificationInternalRequest n = new NotificationInternalRequest();
        n.setReceiverIds(List.of(targetId));
        n.setReceiverRole("USER");
        n.setType(TYPE_LISTEN_INVITE);
        n.setCategory(CATEGORY_INTERACT);
        n.setTitle(inviter + " 邀请你一起听歌");
        n.setContent("房间号 " + room.getRoomNo() + "，点开进入「一起听歌」就能加入");
        // bizId 存房间号，前端点通知直接跳到 /together?room=房间号
        n.setBizId(Long.valueOf(room.getRoomNo()));
        notificationGateway.createBatch(n);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("roomNo", room.getRoomNo());
        data.put("targetId", targetId);
        data.put("targetName", displayName(targetId));
        return data;
    }

    /* ------------------------------------------------------------ 内部工具 */

    private ListenRoom requireRoom(String roomNo) {
        if (!StringUtils.hasText(roomNo)) {
            throw new BizException(CODE_NOT_FOUND, "缺少房间号");
        }
        ListenRoom room = roomMapper.selectOne(new LambdaQueryWrapper<ListenRoom>()
                .eq(ListenRoom::getRoomNo, roomNo.trim())
                .last("limit 1"));
        if (room == null) {
            throw new BizException(CODE_NOT_FOUND, "房间不存在，检查一下房间号");
        }
        return room;
    }

    private ListenRoom requireOwner(Long userId, String roomNo) {
        ListenRoom room = requireRoom(roomNo);
        if (!room.getOwnerId().equals(userId)) {
            throw new BizException(CODE_FORBIDDEN, "只有房主可以操作播放");
        }
        if (!"OPEN".equals(room.getStatus())) {
            throw new BizException(CODE_CLOSED, "房间已关闭");
        }
        return room;
    }

    private ListenRoomMember findMember(Long roomId, Long userId) {
        return memberMapper.selectOne(new LambdaQueryWrapper<ListenRoomMember>()
                .eq(ListenRoomMember::getRoomId, roomId)
                .eq(ListenRoomMember::getUserId, userId)
                .last("limit 1"));
    }

    private void touch(ListenRoomMember member) {
        member.setLastActiveTime(LocalDateTime.now());
        memberMapper.updateById(member);
    }

    /** 加入新房间前先离开其它房间，避免一个人挂在多个房间里 */
    private void leaveOtherRooms(Long userId, Long keepRoomId) {
        List<ListenRoomMember> others = memberMapper.selectList(new LambdaQueryWrapper<ListenRoomMember>()
                .eq(ListenRoomMember::getUserId, userId));
        for (ListenRoomMember m : others) {
            if (!m.getRoomId().equals(keepRoomId)) {
                memberMapper.deleteById(m.getId());
            }
        }
    }

    /** 房主最近一次的房间（房间号固定就靠这条记录复用） */
    private ListenRoom latestOwnedRoom(Long userId) {
        return roomMapper.selectOne(new LambdaQueryWrapper<ListenRoom>()
                .eq(ListenRoom::getOwnerId, userId)
                .orderByDesc(ListenRoom::getId)
                .last("limit 1"));
    }

    /** 关掉房主名下除 keepRoomId 之外的其它进行中房间（历史数据兜底） */
    private void closeOtherOwnedRooms(Long userId, Long keepRoomId) {
        List<ListenRoom> rooms = roomMapper.selectList(new LambdaQueryWrapper<ListenRoom>()
                .eq(ListenRoom::getOwnerId, userId)
                .eq(ListenRoom::getStatus, "OPEN")
                .ne(ListenRoom::getId, keepRoomId));
        for (ListenRoom r : rooms) {
            memberMapper.delete(new LambdaQueryWrapper<ListenRoomMember>()
                    .eq(ListenRoomMember::getRoomId, r.getId()));
            r.setStatus("CLOSED");
            r.setPlaying(0);
            r.setStateTime(LocalDateTime.now());
            roomMapper.updateById(r);
        }
    }

    /** 清理心跳超时的成员（5 分钟没轮询），并留一条 LEAVE 事件 */
    private void reapIdleMembers(Long roomId) {
        LocalDateTime deadline = LocalDateTime.now().minusMinutes(ACTIVE_TIMEOUT_MINUTES);
        List<ListenRoomMember> idle = memberMapper.selectList(new LambdaQueryWrapper<ListenRoomMember>()
                .eq(ListenRoomMember::getRoomId, roomId)
                .lt(ListenRoomMember::getLastActiveTime, deadline));
        for (ListenRoomMember m : idle) {
            memberMapper.deleteById(m.getId());
            insertEvent(roomId, m.getUserId(), ListenRoomEvent.ACTION_LEAVE,
                    displayName(m.getUserId()) + " 离开了房间");
        }
    }

    private List<Map<String, Object>> members(ListenRoom room) {
        List<ListenRoomMember> rows = memberMapper.selectList(new LambdaQueryWrapper<ListenRoomMember>()
                .eq(ListenRoomMember::getRoomId, room.getId())
                .orderByAsc(ListenRoomMember::getId));
        Map<Long, User> users = new LinkedHashMap<>();
        Set<Long> ids = new LinkedHashSet<>();
        for (ListenRoomMember row : rows) {
            ids.add(row.getUserId());
        }
        if (!ids.isEmpty()) {
            for (User user : userMapper.selectBatchIds(ids)) {
                users.put(user.getId(), user);
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (ListenRoomMember row : rows) {
            User user = users.get(row.getUserId());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("userId", row.getUserId());
            item.put("userNo", user == null ? null : user.getUserNo());
            item.put("nickname", user == null ? "用户" + row.getUserId() : nicknameOf(user));
            item.put("avatar", user == null ? null : user.getAvatarUrl());
            item.put("vipType", user == null ? null : user.getVipType());
            item.put("owner", row.getUserId().equals(room.getOwnerId()));
            item.put("joinTime", row.getJoinTime() == null ? null : row.getJoinTime().format(TIME_FMT));
            // 好友标识：与房间房主是好友时前端显示「好友」标签
            item.put("friend", row.getUserId().equals(room.getOwnerId())
                    || followMapper.countMutual(room.getOwnerId(), row.getUserId()) > 0);
            list.add(item);
        }
        return list;
    }

    /** 自 sinceEventId 之后的新事件（升序），前端据此弹「XXX 加入了房间」 */
    private List<Map<String, Object>> events(Long roomId, Long sinceEventId) {
        LambdaQueryWrapper<ListenRoomEvent> wrapper = new LambdaQueryWrapper<ListenRoomEvent>()
                .eq(ListenRoomEvent::getRoomId, roomId);
        if (sinceEventId != null && sinceEventId > 0) {
            wrapper.gt(ListenRoomEvent::getId, sinceEventId);
        } else {
            // 首次进入只回最近几条，避免刷屏
            wrapper.orderByDesc(ListenRoomEvent::getId).last("limit 5");
        }
        List<ListenRoomEvent> rows = eventMapper.selectList(wrapper);
        List<ListenRoomEvent> ordered = new ArrayList<>(rows);
        if (sinceEventId == null || sinceEventId <= 0) {
            ordered.sort((a, b) -> a.getId().compareTo(b.getId()));
        } else {
            ordered.sort((a, b) -> a.getId().compareTo(b.getId()));
            if (ordered.size() > MAX_EVENTS) {
                ordered = ordered.subList(ordered.size() - MAX_EVENTS, ordered.size());
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        // 一轮事件里同一个人可能出现多次，用户信息查一次就够
        Map<Long, User> userCache = new HashMap<>();
        for (ListenRoomEvent row : ordered) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", row.getId());
            item.put("action", row.getAction());
            item.put("userId", row.getUserId());
            User sender = row.getUserId() == null ? null
                    : userCache.computeIfAbsent(row.getUserId(), userMapper::selectById);
            item.put("nickname", sender == null ? (row.getUserId() == null ? null : displayName(row.getUserId()))
                    : nicknameOf(sender));
            item.put("vip", isVipActive(sender));
            item.put("vipType", sender == null ? null : sender.getVipType());
            item.put("detail", row.getDetail());
            item.put("createTime", row.getCreateTime() == null ? null
                    : row.getCreateTime().format(TIME_FMT));
            list.add(item);
        }
        return list;
    }

    /**
     * 发一条弹幕（SVC-09）：房间里所有人都能看到，跟着房间状态轮询一起下发。
     *
     * <p>直接复用 t_listen_room_event（action=DANMAKU），不额外建表：
     * 成员轮询 state 时会带上 sinceEventId 之后的新事件，弹幕和「谁加入了房间」走同一条通道。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> sendDanmaku(Long userId, String roomNo, String text) {
        ListenRoom room = requireRoom(roomNo);
        if (!"OPEN".equals(room.getStatus())) {
            throw new BizException(CODE_CLOSED, "房间已关闭，不能再发弹幕");
        }
        ListenRoomMember member = findMember(room.getId(), userId);
        if (member == null) {
            throw new BizException(CODE_NOT_MEMBER, "你不在这个房间里");
        }
        if (!StringUtils.hasText(text)) {
            throw new BizException(CODE_FORBIDDEN, "弹幕内容不能为空");
        }
        String content = text.trim();
        if (content.length() > DANMAKU_MAX_LENGTH) {
            throw new BizException(CODE_FORBIDDEN, "弹幕最多 " + DANMAKU_MAX_LENGTH + " 个字");
        }
        // 限流：同一个人 2 秒内只能发一条，避免刷屏
        ListenRoomEvent last = eventMapper.selectOne(new LambdaQueryWrapper<ListenRoomEvent>()
                .eq(ListenRoomEvent::getRoomId, room.getId())
                .eq(ListenRoomEvent::getUserId, userId)
                .eq(ListenRoomEvent::getAction, ListenRoomEvent.ACTION_DANMAKU)
                .orderByDesc(ListenRoomEvent::getId)
                .last("limit 1"));
        if (last != null && last.getCreateTime() != null
                && last.getCreateTime().isAfter(LocalDateTime.now().minusSeconds(DANMAKU_INTERVAL_SEC))) {
            throw new BizException(CODE_FORBIDDEN, "弹幕发得太快了，歇 " + DANMAKU_INTERVAL_SEC + " 秒再发");
        }
        ListenRoomEvent event = new ListenRoomEvent();
        event.setRoomId(room.getId());
        event.setUserId(userId);
        event.setAction(ListenRoomEvent.ACTION_DANMAKU);
        event.setDetail(content);
        event.setCreateTime(LocalDateTime.now());
        eventMapper.insert(event);
        touch(member);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", event.getId());
        data.put("action", ListenRoomEvent.ACTION_DANMAKU);
        data.put("userId", userId);
        User sender = userMapper.selectById(userId);
        data.put("nickname", sender == null ? displayName(userId) : nicknameOf(sender));
        data.put("vip", isVipActive(sender));
        data.put("vipType", sender == null ? null : sender.getVipType());
        data.put("detail", content);
        data.put("createTime", event.getCreateTime().format(TIME_FMT));
        return data;
    }

    /** 会员是否在有效期内（弹幕 / 房间动态据此给对方加金色边框，普通用户是白色） */
    private boolean isVipActive(User user) {
        if (user == null || !StringUtils.hasText(user.getVipType())) {
            return false;
        }
        String type = user.getVipType();
        if ("NORMAL".equalsIgnoreCase(type) || "NONE".equalsIgnoreCase(type)) {
            return false;
        }
        return user.getVipExpireTime() != null && user.getVipExpireTime().isAfter(LocalDateTime.now());
    }

    private void insertEvent(Long roomId, Long userId, String action, String detail) {
        ListenRoomEvent event = new ListenRoomEvent();
        event.setRoomId(roomId);
        event.setUserId(userId);
        event.setAction(action);
        event.setDetail(detail);
        // 时间由应用写入（容器里的 MySQL 是 UTC，表的默认值会和页面显示差 8 小时）
        event.setCreateTime(LocalDateTime.now());
        eventMapper.insert(event);
    }

    /** 实时进度：暂停时就是 position_sec，播放中加上从 state_time 起流逝的秒数 */
    private int elapsedSec(ListenRoom room) {
        int base = room.getPositionSec() == null ? 0 : room.getPositionSec();
        if (room.getPlaying() == null || room.getPlaying() != 1 || room.getStateTime() == null) {
            return base;
        }
        // stateTime 是「服务器本地时间」，这里统一按服务器时区差值计算，避免客户端时钟不准
        long seconds = Duration.between(room.getStateTime(), LocalDateTime.now()).getSeconds();
        return (int) Math.max(0, base + Math.max(0, seconds));
    }

    /**
     * 生成 6 位房间号。
     *
     * <p>房间号对房主是长期固定的（房间关闭也不回收），所以这里要检查<b>所有</b>状态的房间，
     * 不能只看 OPEN，否则会跟已关闭房间的号撞上、撞唯一索引。</p>
     */
    private String generateRoomNo() {
        for (int i = 0; i < ROOM_NO_MAX_RETRY; i++) {
            String candidate = String.valueOf(ROOM_NO_BASE + RANDOM.nextInt(ROOM_NO_BOUND));
            long count = roomMapper.selectCount(new LambdaQueryWrapper<ListenRoom>()
                    .eq(ListenRoom::getRoomNo, candidate));
            if (count == 0) {
                return candidate;
            }
        }
        throw new BizException(CODE_NOT_FOUND, "房间号生成失败，请稍后重试");
    }

    private String defaultTitle(Long userId) {
        return displayName(userId) + " 的房间";
    }

    private String displayName(Long userId) {
        if (userId == null) {
            return "好友";
        }
        User user = userMapper.selectById(userId);
        return user == null ? "用户" + userId : nicknameOf(user);
    }

    private String nicknameOf(User user) {
        return StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
    }

    private String trim(String value, int max) {
        String text = value.trim();
        return text.length() > max ? text.substring(0, max) : text;
    }

    /** 供其它服务/调试使用：房间状态里的时间统一按服务器时区格式化 */
    private static final ZoneId ZONE = ZoneId.systemDefault();
}
