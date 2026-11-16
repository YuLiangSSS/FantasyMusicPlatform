package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.music.dto.FollowResult;
import com.fantasy.music.entity.SingerFollow;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.mapper.SingerFollowMapper;
import com.fantasy.music.mapper.SingerInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    private final SingerFollowMapper followMapper;
    private final SingerInfoMapper singerMapper;
    private final CatalogIndexService indexService;

    /** 当前用户是否已关注该歌手；未登录或歌手为空一律 false（详情页公开可访问） */
    public boolean isFollowing(Long singerId, Long userId) {
        if (singerId == null || userId == null) {
            return false;
        }
        Long count = followMapper.selectCount(new LambdaQueryWrapper<SingerFollow>()
                .eq(SingerFollow::getUserId, userId)
                .eq(SingerFollow::getSingerId, singerId));
        return count != null && count > 0;
    }

    /** 关注：幂等，重复点击不会把粉丝数加两次 */
    @Transactional
    public FollowResult follow(Long singerId, Long userId) {
        requireLogin(userId);
        requireSinger(singerId);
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
        return currentState(singerId, true);
    }

    /** 取关：幂等，没关注过也不会把粉丝数减成负数 */
    @Transactional
    public FollowResult unfollow(Long singerId, Long userId) {
        requireLogin(userId);
        requireSinger(singerId);
        int removed = followMapper.delete(new LambdaQueryWrapper<SingerFollow>()
                .eq(SingerFollow::getUserId, userId)
                .eq(SingerFollow::getSingerId, singerId));
        if (removed > 0) {
            bumpFollower(singerId, -1);
        }
        return currentState(singerId, false);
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
