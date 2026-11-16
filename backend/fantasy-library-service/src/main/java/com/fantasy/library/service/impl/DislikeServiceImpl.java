package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.model.SongVO;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.dto.DislikeState;
import com.fantasy.library.entity.UserDislike;
import com.fantasy.library.mapper.UserDislikeMapper;
import com.fantasy.library.service.DislikeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * 不感兴趣实现：
 * <ul>
 *     <li>提交时快照歌手 ID，用于「同歌手被多次点不感兴趣」的降权</li>
 *     <li>每次提交/撤销都清掉该用户的推荐池缓存，下一次刷新立即生效</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DislikeServiceImpl implements DislikeService {

    private final UserDislikeMapper dislikeMapper;
    private final MusicGateway musicGateway;
    private final StringRedisTemplate redisTemplate;

    @Value("${fantasy.recommend.mute-artist-days:7}")
    private int muteArtistDays;

    @Value("${fantasy.recommend.mute-artist-threshold:2}")
    private int muteArtistThreshold;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DislikeState dislike(Long userId, Long songId) {
        UserDislike exists = find(userId, songId);
        if (exists == null) {
            SongVO song = musicGateway.song(songId);
            UserDislike row = new UserDislike();
            row.setUserId(userId);
            row.setSongId(songId);
            row.setArtistId(song.getArtistId());
            row.setScope("SONG");
            try {
                dislikeMapper.insert(row);
            } catch (DuplicateKeyException e) {
                // 并发重复提交：唯一索引兜底，按已存在处理
                log.debug("[不感兴趣] 重复提交 userId={} songId={}", userId, songId);
            }
        }
        evictRecommendCache(userId);
        return new DislikeState(true, count(userId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DislikeState undo(Long userId, Long songId) {
        UserDislike exists = find(userId, songId);
        if (exists != null) {
            dislikeMapper.deleteById(exists.getId());
            evictRecommendCache(userId);
        }
        return new DislikeState(false, count(userId));
    }

    @Override
    public List<Long> songIds(Long userId) {
        return dislikeMapper.songIds(userId);
    }

    @Override
    public List<Long> mutedArtistIds(Long userId) {
        return dislikeMapper.mutedArtistIds(userId, Math.max(1, muteArtistDays), Math.max(2, muteArtistThreshold));
    }

    @Override
    public List<com.fantasy.library.dto.DislikeItemVO> blockedList(Long userId) {
        List<UserDislike> rows = dislikeMapper.selectList(new LambdaQueryWrapper<UserDislike>()
                .eq(UserDislike::getUserId, userId)
                .orderByDesc(UserDislike::getCreateTime));
        // 已过期的屏蔽不再展示（懒加载时直接过滤）
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        rows = rows.stream()
                .filter(r -> r.getExpireTime() == null || r.getExpireTime().isAfter(now))
                .toList();
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> songIds = rows.stream().map(UserDislike::getSongId).distinct().toList();
        Map<Long, SongVO> songMap = new java.util.HashMap<>();
        try {
            for (SongVO s : musicGateway.songs(songIds)) {
                songMap.put(s.getId(), s);
            }
        } catch (Exception e) {
            log.warn("[屏蔽列表] 批量取歌失败 userId={}：{}", userId, e.getMessage());
        }
        List<com.fantasy.library.dto.DislikeItemVO> items = new java.util.ArrayList<>();
        for (UserDislike row : rows) {
            com.fantasy.library.dto.DislikeItemVO item = new com.fantasy.library.dto.DislikeItemVO();
            item.setId(row.getId());
            item.setSongId(row.getSongId());
            item.setScope(row.getScope() == null ? "SONG" : row.getScope());
            item.setExpireTime(row.getExpireTime());
            item.setCreateTime(row.getCreateTime());
            SongVO s = songMap.get(row.getSongId());
            if (s != null) {
                item.setTitle(s.getTitle());
                item.setArtistName(s.getArtistName());
                item.setCoverUrl(s.getCoverUrl());
            }
            items.add(item);
        }
        return items;
    }

    private UserDislike find(Long userId, Long songId) {
        return dislikeMapper.selectOne(new LambdaQueryWrapper<UserDislike>()
                .eq(UserDislike::getUserId, userId)
                .eq(UserDislike::getSongId, songId)
                .last("limit 1"));
    }

    private long count(Long userId) {
        return dislikeMapper.selectCount(new LambdaQueryWrapper<UserDislike>()
                .eq(UserDislike::getUserId, userId));
    }

    private void evictRecommendCache(Long userId) {
        try {
            redisTemplate.delete(RedisKeys.recommendGuessLike(userId));
        } catch (Exception e) {
            log.warn("[不感兴趣] 清理推荐缓存失败 userId={}：{}", userId, e.getMessage());
        }
    }
}
