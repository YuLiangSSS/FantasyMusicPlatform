package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.music.dto.FollowResult;
import com.fantasy.music.entity.SingerFollow;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.mapper.SingerFollowMapper;
import com.fantasy.music.mapper.SingerInfoMapper;
import com.fantasy.music.mapper.UserFollowLinkMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 关注 / 取关歌手。
 *
 * <p>歌手详情页的粉丝数读的是 Redis（{@code fantasy:music:artist:{id}}），只改 MySQL 不会生效，
 * 所以每次变更后都要通过 {@link CatalogIndexService#syncArtist} 回写缓存。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SingerFollowService {

    /** 关注歌手列表最多返回多少条，防止极端账号把接口拖慢 */
    private static final int MAX_ARTISTS = 200;

    private final SingerFollowMapper followMapper;
    private final SingerInfoMapper singerMapper;
    private final UserFollowLinkMapper userLinkMapper;
    private final CatalogIndexService indexService;

    /**
     * 当前用户是否已关注该歌手；未登录或歌手为空一律 false（详情页公开可访问）。
     *
     * <p>绑定了平台账号的歌手，关注他的账号也等同于关注这个歌手（用户主页点的关注），
     * 所以这里两边都查一下，避免「在账号主页关注了，歌手页还显示未关注」。</p>
     */
    public boolean isFollowing(Long singerId, Long userId) {
        if (singerId == null || userId == null) {
            return false;
        }
        Long count = followMapper.selectCount(new LambdaQueryWrapper<SingerFollow>()
                .eq(SingerFollow::getUserId, userId)
                .eq(SingerFollow::getSingerId, singerId));
        if (count != null && count > 0) {
            return true;
        }
        SingerInfo singer = singerMapper.selectById(singerId);
        return linkedUserFollow(singer, userId);
    }

    /**
     * 某人关注的歌手列表，按关注时间倒序（最新的在前）。
     *
     * <p>个人中心的「关注」里要能看到关注的歌手：用户主页只查 {@code t_user_follow}，
     * 歌手是另一套关系，得单独取一次。</p>
     *
     * @param userId 为空（未登录）时抛 401
     */
    public List<ArtistVO> followingArtists(Long userId) {
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED);
        }
        List<SingerFollow> rows = followMapper.selectList(new LambdaQueryWrapper<SingerFollow>()
                .eq(SingerFollow::getUserId, userId)
                .orderByDesc(SingerFollow::getId)
                .last("limit " + MAX_ARTISTS));
        if (rows.isEmpty()) {
            return new ArrayList<>();
        }
        // 保序去重：同一歌手理论上只有一条，重复数据也只展示一次
        Set<Long> ids = new LinkedHashSet<>();
        for (SingerFollow row : rows) {
            if (row.getSingerId() != null) {
                ids.add(row.getSingerId());
            }
        }
        if (ids.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, SingerInfo> singers = new LinkedHashMap<>();
        for (SingerInfo singer : singerMapper.selectBatchIds(ids)) {
            singers.put(singer.getId(), singer);
        }
        List<ArtistVO> list = new ArrayList<>();
        for (Long id : ids) {
            SingerInfo singer = singers.get(id);
            // 歌手被删 / 下架后不再出现在列表里
            if (singer == null || "DISABLED".equalsIgnoreCase(singer.getStatus())) {
                continue;
            }
            list.add(toArtistVO(singer));
        }
        return list;
    }

    private ArtistVO toArtistVO(SingerInfo singer) {
        ArtistVO vo = new ArtistVO();
        vo.setId(singer.getId());
        vo.setUserId(singer.getUserId());
        vo.setName(singer.getName());
        vo.setAvatarUrl(singer.getAvatarUrl());
        vo.setCoverUrl(singer.getCoverUrl());
        vo.setBio(singer.getBio());
        vo.setGenre(singer.getGenre());
        vo.setRegion(singer.getRegion());
        vo.setFollowerCount(singer.getFollowerCount() == null ? 0L : singer.getFollowerCount());
        vo.setSongCount(singer.getSongCount() == null ? 0 : singer.getSongCount());
        vo.setAlbumCount(singer.getAlbumCount() == null ? 0 : singer.getAlbumCount());
        vo.setPinyin(singer.getPinyin());
        vo.setInitials(singer.getInitials());
        return vo;
    }

    /** 关注：幂等，重复点击不会把粉丝数加两次 */
    @Transactional
    public FollowResult follow(Long singerId, Long userId) {
        requireLogin(userId);
        SingerInfo singer = requireSinger(singerId);
        boolean created = false;
        try {
            SingerFollow follow = new SingerFollow();
            follow.setUserId(userId);
            follow.setSingerId(singerId);
            followMapper.insert(follow);
            created = true;
        } catch (DuplicateKeyException e) {
            // 唯一键 uk_user_singer 兜住并发/重复点击：已关注就直接返回当前状态
            log.debug("[关注] 重复关注忽略 singerId={} userId={}", singerId, userId);
        }
        if (created) {
            bumpFollower(singerId, 1);
        }
        // 歌手绑定了平台账号：同时补一条账号关注，保证「关注歌手」= 「关注这个人」
        linkUserFollow(singer, userId);
        return currentState(singerId, true);
    }

    /** 取关：幂等，没关注过也不会把粉丝数减成负数 */
    @Transactional
    public FollowResult unfollow(Long singerId, Long userId) {
        requireLogin(userId);
        SingerInfo singer = requireSinger(singerId);
        int removed = followMapper.delete(new LambdaQueryWrapper<SingerFollow>()
                .eq(SingerFollow::getUserId, userId)
                .eq(SingerFollow::getSingerId, singerId));
        if (removed > 0) {
            bumpFollower(singerId, -1);
            unlinkUserFollow(singer, userId);
        }
        return currentState(singerId, false);
    }

    /** 歌手是否有对应账号，且这个账号正被当前用户关注 */
    private boolean linkedUserFollow(SingerInfo singer, Long userId) {
        if (singer == null || singer.getUserId() == null || userId == null) {
            return false;
        }
        return userLinkMapper.count(userId, singer.getUserId()) > 0;
    }

    /** 关注歌手时同步关注账号（自己关注自己的歌手身份时跳过） */
    private void linkUserFollow(SingerInfo singer, Long userId) {
        if (singer == null || singer.getUserId() == null || singer.getUserId().equals(userId)) {
            return;
        }
        try {
            userLinkMapper.link(userId, singer.getUserId());
        } catch (Exception e) {
            // 账号关注同步失败不能让关注歌手整体失败：歌手关系已经写成功了
            log.warn("[关注] 同步账号关注失败 singerId={} singerUserId={} userId={}",
                    singer.getId(), singer.getUserId(), userId, e);
        }
    }

    private void unlinkUserFollow(SingerInfo singer, Long userId) {
        if (singer == null || singer.getUserId() == null || singer.getUserId().equals(userId)) {
            return;
        }
        try {
            userLinkMapper.unlink(userId, singer.getUserId());
        } catch (Exception e) {
            log.warn("[取关] 同步取消账号关注失败 singerId={} singerUserId={} userId={}",
                    singer.getId(), singer.getUserId(), userId, e);
        }
    }

    private void requireLogin(Long userId) {
        if (userId == null) {
            throw BizException.of(ErrorCode.UNAUTHORIZED);
        }
    }

    private SingerInfo requireSinger(Long singerId) {
        SingerInfo singer = singerId == null ? null : singerMapper.selectById(singerId);
        if (singer == null) {
            throw BizException.of(ErrorCode.ARTIST_NOT_FOUND);
        }
        return singer;
    }

    /** 原子增减粉丝数，并把最新歌手资料写回 Redis（详情页/榜单都读缓存） */
    private void bumpFollower(Long singerId, int delta) {
        UpdateWrapper<SingerInfo> update = new UpdateWrapper<>();
        update.eq("id", singerId);
        // GREATEST 兜底：历史数据里 follower_count 可能和关注表对不上，别减出负数
        update.setSql(delta > 0
                ? "follower_count = follower_count + 1"
                : "follower_count = GREATEST(follower_count, 1) - 1");
        singerMapper.update(null, update);
        SingerInfo fresh = singerMapper.selectById(singerId);
        if (fresh != null) {
            indexService.syncArtist(fresh);
        }
    }

    private FollowResult currentState(Long singerId, boolean following) {
        SingerInfo singer = singerMapper.selectById(singerId);
        FollowResult result = new FollowResult();
        result.setFollowing(following);
        result.setFollowerCount(singer == null || singer.getFollowerCount() == null ? 0L : singer.getFollowerCount());
        return result;
    }
}
