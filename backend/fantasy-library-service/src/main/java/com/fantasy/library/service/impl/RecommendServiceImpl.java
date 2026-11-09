package com.fantasy.library.service.impl;

import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.util.JsonUtils;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.dto.GuessLikeResult;
import com.fantasy.library.dto.RecommendPool;
import com.fantasy.library.mapper.PlayHistoryMapper;
import com.fantasy.library.service.DislikeService;
import com.fantasy.library.service.FavoriteService;
import com.fantasy.library.service.PreferenceService;
import com.fantasy.library.service.RecommendService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 「猜你喜欢」推荐：
 * <ol>
 *     <li>行为采集：最近 30 天的播放记录（t_play_history）与收藏（t_favorite）</li>
 *     <li>流派召回：按「收藏 +3 / 播放 +1」给流派打分，取权重最高的 3 个流派</li>
 *     <li>热度排序：召回歌曲按全站播放量降序，组成 20 首推荐池</li>
 *     <li>过滤：排除已收藏 / 最近播放过的歌曲，避免重复推荐</li>
 *     <li>冷启动：没有任何行为时直接返回全站热门</li>
 *     <li>缓存：推荐池写入 Redis（1 小时），「换一批」在池内翻页，不重复查库</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendServiceImpl implements RecommendService {

    private static final int BEHAVIOR_SAMPLE_LIMIT = 100;

    private final FavoriteService favoriteService;
    private final PlayHistoryMapper playHistoryMapper;
    private final MusicGateway musicGateway;
    private final DislikeService dislikeService;
    private final StringRedisTemplate redisTemplate;
    /** SVC-10：偏好画像（定时任务落库）优先，未命中时回落到实时计算 */
    private final PreferenceService preferenceService;

    @Value("${fantasy.recommend.cache-ttl-seconds:3600}")
    private long cacheTtlSeconds;

    @Value("${fantasy.recommend.behavior-window-days:30}")
    private int behaviorWindowDays;

    @Value("${fantasy.recommend.pool-size:20}")
    private int poolSize;

    @Value("${fantasy.recommend.top-genres:3}")
    private int topGenres;

    @Override
    public GuessLikeResult guessLike(Long userId, int page, int size, boolean refresh) {
        int pageSize = Math.max(1, Math.min(size, 20));
        RecommendPool pool = refresh ? null : readPool(userId);
        boolean cached = pool != null;
        if (pool == null) {
            pool = buildPool(userId);
            writePool(userId, pool);
        }

        List<SongVO> all = pool.getSongs() == null ? List.of() : pool.getSongs();
        int total = all.size();
        int wantedPage = Math.max(page, 1);
        int from = (wantedPage - 1) * pageSize;
        int effectivePage = wantedPage;
        if (total > 0 && from >= total) {
            // 翻完一轮后回到第一批，保证「换一批」永远有内容
            effectivePage = 1;
            from = 0;
        }
        int to = Math.min(from + pageSize, total);

        GuessLikeResult result = new GuessLikeResult();
        result.setSongs(total == 0 ? new ArrayList<>() : new ArrayList<>(all.subList(from, to)));
        result.setSource(pool.getSource());
        result.setGenres(pool.getGenres() == null ? new ArrayList<>() : pool.getGenres());
        result.setPage(effectivePage);
        result.setSize(pageSize);
        result.setTotal(total);
        result.setHasMore(total > pageSize);
        result.setCached(cached);
        log.debug("[猜你喜欢] userId={} page={} size={} total={} source={} cached={}",
                userId, effectivePage, pageSize, total, pool.getSource(), cached);
        return result;
    }

    // ---------------------------------------------------------------- 推荐池构建

    private RecommendPool buildPool(Long userId) {
        List<Long> favoriteIds = safeFavorites(userId);
        Set<Long> favoriteSet = new LinkedHashSet<>(favoriteIds);
        List<Long> playedIds = safePlayed(userId);
        Set<Long> behaviorIds = new LinkedHashSet<>(favoriteIds);
        behaviorIds.addAll(playedIds);
        // 负反馈：不感兴趣的歌曲直接排除；被频繁点不感兴趣的歌手暂时屏蔽
        Set<Long> dislikedIds = new HashSet<>(safeDislikes(userId));
        Set<Long> mutedArtistIds = new HashSet<>(safeMutedArtists(userId));

        if (behaviorIds.isEmpty()) {
            log.info("[猜你喜欢] userId={} 无行为记录，冷启动返回全站热门（排除不感兴趣 {} 首 / 歌手 {} 位）",
                    userId, dislikedIds.size(), mutedArtistIds.size());
            return hotPool(dislikedIds, mutedArtistIds);
        }

        List<SongVO> behaviorSongs;
        try {
            behaviorSongs = musicGateway.songs(new ArrayList<>(behaviorIds));
        } catch (Exception e) {
            log.warn("[猜你喜欢] userId={} 拉取行为歌曲失败，降级为全站热门：{}", userId, e.getMessage());
            return hotPool(dislikedIds, mutedArtistIds);
        }

        Map<String, Integer> genreWeights = new LinkedHashMap<>();
        for (SongVO song : behaviorSongs) {
            if (!StringUtils.hasText(song.getGenre())) {
                continue;
            }
            int weight = favoriteSet.contains(song.getId()) ? 3 : 1;
            genreWeights.merge(song.getGenre(), weight, Integer::sum);
        }
        List<String> topGenresList = genreWeights.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(Math.max(1, topGenres))
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());
        if (topGenresList.isEmpty()) {
            return hotPool(dislikedIds, mutedArtistIds);
        }

        // SVC-10：优先用「偏好画像」里的曲风（播放1分/收藏3分、近30天，定时任务已落库），
        // 读不到或为空时沿用上面的实时计算结果，保证行为不变。
        try {
            String preferred = preferenceService.topGenreOf(userId);
            if (StringUtils.hasText(preferred)) {
                List<String> merged = new ArrayList<>();
                merged.add(preferred);
                for (String genre : topGenresList) {
                    if (!genre.equals(preferred)) {
                        merged.add(genre);
                    }
                }
                topGenresList = merged.stream().limit(Math.max(1, topGenres)).toList();
            }
        } catch (Exception e) {
            log.debug("[猜你喜欢] userId={} 读取偏好画像失败，使用实时计算：{}", userId, e.getMessage());
        }

        Set<Long> seen = new HashSet<>();
        List<SongVO> candidates = new ArrayList<>();
        for (String genre : topGenresList) {
            for (SongVO song : musicGateway.songsByGenre(genre, 60)) {
                if (song.getId() == null
                        || behaviorIds.contains(song.getId())
                        || dislikedIds.contains(song.getId())
                        || (song.getArtistId() != null && mutedArtistIds.contains(song.getArtistId()))
                        || !seen.add(song.getId())) {
                    continue;
                }
                candidates.add(song);
            }
        }
        candidates.sort(Comparator.comparingLong((SongVO s) -> s.getPlayCount() == null ? 0 : s.getPlayCount())
                .reversed());
        if (candidates.size() > poolSize) {
            candidates = new ArrayList<>(candidates.subList(0, poolSize));
        }
        if (candidates.isEmpty()) {
            log.info("[猜你喜欢] userId={} 召回为空，降级为全站热门", userId);
            return hotPool(dislikedIds, mutedArtistIds);
        }

        RecommendPool pool = new RecommendPool();
        pool.setSongs(candidates);
        pool.setSource("GENRE");
        pool.setGenres(topGenresList);
        pool.setCreatedAt(System.currentTimeMillis());
        log.info("[猜你喜欢] userId={} 召回流派={} 候选={} 已过滤行为歌曲={} 不感兴趣={} 屏蔽歌手={}",
                userId, topGenresList, candidates.size(), behaviorIds.size(),
                dislikedIds.size(), mutedArtistIds.size());
        return pool;
    }

    private RecommendPool hotPool(Set<Long> dislikedIds, Set<Long> mutedArtistIds) {
        List<SongVO> songs = musicGateway.hotSongs(Math.min(100, Math.max(poolSize * 3, 40))).stream()
                .filter(song -> song.getId() != null && !dislikedIds.contains(song.getId()))
                .filter(song -> song.getArtistId() == null || !mutedArtistIds.contains(song.getArtistId()))
                .limit(poolSize)
                .collect(Collectors.toList());
        RecommendPool pool = new RecommendPool();
        pool.setSongs(songs);
        pool.setSource("HOT");
        pool.setGenres(new ArrayList<>());
        pool.setCreatedAt(System.currentTimeMillis());
        return pool;
    }

    private List<Long> safeFavorites(Long userId) {
        try {
            List<Long> ids = favoriteService.ids(userId);
            return ids.size() > BEHAVIOR_SAMPLE_LIMIT ? ids.subList(0, BEHAVIOR_SAMPLE_LIMIT) : ids;
        } catch (Exception e) {
            log.warn("[猜你喜欢] 读取收藏失败 userId={}：{}", userId, e.getMessage());
            return List.of();
        }
    }

    private List<Long> safePlayed(Long userId) {
        try {
            List<Long> ids = playHistoryMapper.playedSongIds(userId, Math.max(1, behaviorWindowDays));
            return ids.size() > BEHAVIOR_SAMPLE_LIMIT ? ids.subList(0, BEHAVIOR_SAMPLE_LIMIT) : ids;
        } catch (Exception e) {
            log.warn("[猜你喜欢] 读取播放记录失败 userId={}：{}", userId, e.getMessage());
            return List.of();
        }
    }

    private List<Long> safeDislikes(Long userId) {
        try {
            return dislikeService.songIds(userId);
        } catch (Exception e) {
            log.warn("[猜你喜欢] 读取不感兴趣列表失败 userId={}：{}", userId, e.getMessage());
            return List.of();
        }
    }

    private List<Long> safeMutedArtists(Long userId) {
        try {
            return dislikeService.mutedArtistIds(userId);
        } catch (Exception e) {
            log.warn("[猜你喜欢] 读取屏蔽歌手失败 userId={}：{}", userId, e.getMessage());
            return List.of();
        }
    }

    // ---------------------------------------------------------------- 缓存

    private RecommendPool readPool(Long userId) {
        String key = RedisKeys.recommendGuessLike(userId);
        try {
            String json = redisTemplate.opsForValue().get(key);
            if (!StringUtils.hasText(json)) {
                return null;
            }
            return JsonUtils.fromJson(json, RecommendPool.class);
        } catch (Exception e) {
            log.warn("[猜你喜欢] 读取缓存失败 userId={}：{}", userId, e.getMessage());
            return null;
        }
    }

    private void writePool(Long userId, RecommendPool pool) {
        try {
            redisTemplate.opsForValue().set(RedisKeys.recommendGuessLike(userId), JsonUtils.toJson(pool),
                    Math.max(60, cacheTtlSeconds), TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("[猜你喜欢] 写入缓存失败 userId={}：{}", userId, e.getMessage());
        }
    }
}
