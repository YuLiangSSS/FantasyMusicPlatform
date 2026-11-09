package com.fantasy.library.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.util.JsonUtils;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.entity.Favorite;
import com.fantasy.library.entity.PlayHistory;
import com.fantasy.library.entity.RecUserPreference;
import com.fantasy.library.mapper.FavoriteMapper;
import com.fantasy.library.mapper.PlayHistoryMapper;
import com.fantasy.library.mapper.RecUserPreferenceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 用户偏好计算与落库（SVC-10「用户偏好计算」）。
 *
 * <p>口径：近 {@code window-days} 天，播放记 1 分、收藏记 3 分，按曲风累加。
 * 之前偏好只在「猜你喜欢」里临时算，不落库；现在写进 {@code rec_user_preference}，
 * 推荐、周报、创作者看板都能复用，并支持定时重算。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PreferenceService {

    private static final int FAVORITE_WEIGHT = 3;
    private static final int PLAY_WEIGHT = 1;
    private static final int SAMPLE_LIMIT = 800;

    private final PlayHistoryMapper playHistoryMapper;
    private final FavoriteMapper favoriteMapper;
    private final RecUserPreferenceMapper preferenceMapper;
    private final MusicGateway musicGateway;

    @Value("${fantasy.recommend.preference-window-days:30}")
    private int windowDays;

    /** 重算并落库；无行为时写入空偏好（topGenre 为 null），保证接口有稳定返回 */
    @Transactional(rollbackFor = Exception.class)
    public RecUserPreference refresh(Long userId) {
        LocalDateTime from = LocalDate.now().minusDays(Math.max(windowDays, 1) - 1L).atStartOfDay();

        List<PlayHistory> plays = playHistoryMapper.selectList(new LambdaQueryWrapper<PlayHistory>()
                .eq(PlayHistory::getUserId, userId)
                .eq(PlayHistory::getActionType, "PLAY")
                .ge(PlayHistory::getCreateTime, from)
                .orderByDesc(PlayHistory::getId)
                .last("limit " + SAMPLE_LIMIT));
        List<Favorite> favorites = favoriteMapper.selectList(new LambdaQueryWrapper<Favorite>()
                .eq(Favorite::getUserId, userId)
                .ge(Favorite::getCreateTime, from)
                .orderByDesc(Favorite::getId)
                .last("limit " + SAMPLE_LIMIT));

        List<Long> songIds = new ArrayList<>();
        plays.forEach(p -> songIds.add(p.getSongId()));
        favorites.forEach(f -> songIds.add(f.getSongId()));
        Map<Long, SongVO> songs = loadSongs(songIds);

        Map<String, Long> weights = new LinkedHashMap<>();
        for (PlayHistory play : plays) {
            mergeGenre(weights, songs.get(play.getSongId()), PLAY_WEIGHT);
        }
        for (Favorite favorite : favorites) {
            mergeGenre(weights, songs.get(favorite.getSongId()), FAVORITE_WEIGHT);
        }

        Map<String, Long> sorted = weights.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
                        (a, b) -> a, LinkedHashMap::new));

        RecUserPreference preference = preferenceMapper.selectOne(new LambdaQueryWrapper<RecUserPreference>()
                .eq(RecUserPreference::getUserId, userId)
                .last("limit 1"));
        if (preference == null) {
            preference = new RecUserPreference();
            preference.setUserId(userId);
        }
        preference.setWindowDays(windowDays);
        preference.setPlayCount(plays.size());
        preference.setFavoriteCount(favorites.size());
        preference.setTopGenre(sorted.isEmpty() ? null : sorted.keySet().iterator().next());
        preference.setGenreJson(JsonUtils.toJson(sorted));
        if (preference.getId() == null) {
            try {
                preferenceMapper.insert(preference);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                // 并发首次访问：另一请求已插入（uk_user），改成更新它
                RecUserPreference existing = preferenceMapper.selectOne(
                        new LambdaQueryWrapper<RecUserPreference>()
                                .eq(RecUserPreference::getUserId, userId)
                                .last("limit 1"));
                if (existing == null) {
                    throw e;
                }
                preference.setId(existing.getId());
                preferenceMapper.updateById(preference);
            }
        } else {
            preferenceMapper.updateById(preference);
        }
        log.debug("[偏好] 用户 {} 重算完成：曲风权重 {} 播放 {} 收藏 {}",
                userId, sorted, plays.size(), favorites.size());
        return preference;
    }

    /** 读偏好；没有记录、快照为空或超过 10 分钟则重算并落库 */
    public Map<String, Object> summary(Long userId) {
        RecUserPreference preference = preferenceMapper.selectOne(new LambdaQueryWrapper<RecUserPreference>()
                .eq(RecUserPreference::getUserId, userId)
                .last("limit 1"));
        if (isStale(preference)) {
            preference = refresh(userId);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("userId", preference.getUserId());
        result.put("topGenre", preference.getTopGenre());
        result.put("genreWeights", parseWeights(preference.getGenreJson()));
        result.put("playCount", preference.getPlayCount());
        result.put("favoriteCount", preference.getFavoriteCount());
        result.put("windowDays", preference.getWindowDays());
        result.put("updateTime", preference.getUpdateTime());
        return result;
    }

    /** 供推荐 / 报告复用：取偏好曲风，没有返回 null */
    public String topGenreOf(Long userId) {
        RecUserPreference preference = preferenceMapper.selectOne(new LambdaQueryWrapper<RecUserPreference>()
                .eq(RecUserPreference::getUserId, userId)
                .last("limit 1"));
        return preference == null ? null : preference.getTopGenre();
    }

    // ---------------------------------------------------------------- 私有

    /**
     * 快照是否过期：没有记录、曲风权重为空（曲库服务当时不可用导致），或超过 10 分钟。
     * 之前只判断「没有记录」，会让一次失败的空快照长期生效。
     */
    private boolean isStale(RecUserPreference preference) {
        if (preference == null) {
            return true;
        }
        String json = preference.getGenreJson();
        if (json == null || json.isBlank() || "{}".equals(json.trim())) {
            return true;
        }
        return preference.getUpdateTime() == null
                || preference.getUpdateTime().isBefore(LocalDateTime.now().minusMinutes(10));
    }

    private void mergeGenre(Map<String, Long> weights, SongVO song, int weight) {
        if (song == null || song.getGenre() == null || song.getGenre().isBlank()) {
            return;
        }
        weights.merge(song.getGenre(), (long) weight, Long::sum);
    }

    private Map<Long, SongVO> loadSongs(List<Long> songIds) {
        List<Long> distinct = songIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinct.isEmpty()) {
            return Map.of();
        }
        try {
            return musicGateway.songs(distinct).stream()
                    .collect(Collectors.toMap(SongVO::getId, Function.identity(), (a, b) -> a));
        } catch (Exception e) {
            log.warn("[偏好] 拉取歌曲信息失败，本次按空偏好处理：{}", e.getMessage());
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Long> parseWeights(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return JsonUtils.fromJson(json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }
}
