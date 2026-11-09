package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.util.JsonUtils;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.dto.AchievementVO;
import com.fantasy.library.dto.WeeklyReportVO;
import com.fantasy.library.entity.Achievement;
import com.fantasy.library.entity.Comment;
import com.fantasy.library.entity.Favorite;
import com.fantasy.library.entity.PlayHistory;
import com.fantasy.library.entity.RecListenReport;
import com.fantasy.library.entity.UserAchievement;
import com.fantasy.library.mapper.AchievementMapper;
import com.fantasy.library.mapper.CommentMapper;
import com.fantasy.library.mapper.FavoriteMapper;
import com.fantasy.library.mapper.PlayHistoryMapper;
import com.fantasy.library.mapper.RecListenReportMapper;
import com.fantasy.library.mapper.UserAchievementMapper;
import com.fantasy.library.service.ListeningReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 听歌报告与成就实现（SRS REC-03 / REC-04）。
 *
 * <p>周报按最近 7 天的 {@code t_play_history} 实时聚合（曲风/歌手来自曲库读模型），
 * 成就按 {@code t_achievement.metric} 口径统计并在达标时自动写入 {@code t_user_achievement}。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ListeningReportServiceImpl implements ListeningReportService {

    private static final int REPORT_DAYS = 7;
    private static final int TOP_LIMIT = 5;

    private final PlayHistoryMapper playHistoryMapper;
    private final FavoriteMapper favoriteMapper;
    private final CommentMapper commentMapper;
    private final AchievementMapper achievementMapper;
    private final UserAchievementMapper userAchievementMapper;
    private final RecListenReportMapper recListenReportMapper;
    private final MusicGateway musicGateway;

    // ---------------------------------------------------------------- 周报

    @Override
    public WeeklyReportVO weekly(Long userId) {
        LocalDate today = LocalDate.now();
        return compute(userId, today.minusDays(REPORT_DAYS - 1L), today);
    }

    /**
     * 生成并落库「某个自然周（周一起）」的周报快照。
     *
     * <p>之前是把滚动 7 天的窗口直接当周报存，week_start 每天都会变，
     * 导致「往期周报」一天多一条、区间互相重叠 6 天；这里改为按自然周对齐。</p>
     */
    @Override
    public WeeklyReportVO snapshotWeek(Long userId, LocalDate weekStart) {
        LocalDate start = weekStart.with(DayOfWeek.MONDAY);
        WeeklyReportVO vo = compute(userId, start, start.plusDays(6));
        persistSnapshot(userId, vo);
        return vo;
    }

    /** 周报核心聚合：统计 [start, end] 区间内的播放行为 */
    private WeeklyReportVO compute(Long userId, LocalDate start, LocalDate end) {
        LocalDateTime from = start.atStartOfDay();
        LocalDateTime to = end.plusDays(1).atStartOfDay();

        List<PlayHistory> records = playHistoryMapper.selectList(new LambdaQueryWrapper<PlayHistory>()
                .eq(PlayHistory::getUserId, userId)
                .eq(PlayHistory::getActionType, "PLAY")
                .ge(PlayHistory::getCreateTime, from)
                .lt(PlayHistory::getCreateTime, to));

        WeeklyReportVO vo = new WeeklyReportVO();
        vo.setStartDate(start.toString());
        vo.setEndDate(end.toString());
        vo.setPlayCount(records.size());
        vo.setCompletedCount(records.stream().filter(r -> Boolean.TRUE.equals(r.getIsCompleted())).count());
        long totalSeconds = records.stream().mapToLong(r -> r.getPlayDuration() == null ? 0 : r.getPlayDuration()).sum();
        vo.setTotalSeconds(totalSeconds);
        vo.setTotalMinutes(totalSeconds / 60);

        Map<Long, SongVO> songs = loadSongs(records.stream().map(PlayHistory::getSongId).collect(Collectors.toSet()));
        vo.setUniqueSongs(records.stream().map(PlayHistory::getSongId).distinct().count());
        vo.setUniqueArtists(records.stream()
                .map(r -> songs.get(r.getSongId()))
                .filter(s -> s != null && s.getArtistId() != null)
                .map(SongVO::getArtistId).distinct().count());

        Map<Long, Long> countBySong = records.stream()
                .collect(Collectors.groupingBy(PlayHistory::getSongId, LinkedHashMap::new, Collectors.counting()));
        Map<Long, Long> secondsBySong = records.stream()
                .collect(Collectors.groupingBy(PlayHistory::getSongId, LinkedHashMap::new,
                        Collectors.summingLong(r -> r.getPlayDuration() == null ? 0 : r.getPlayDuration())));

        Map<String, Long> genreCount = new LinkedHashMap<>();
        Map<String, Long> artistCount = new LinkedHashMap<>();
        countBySong.forEach((songId, count) -> {
            SongVO song = songs.get(songId);
            if (song == null) {
                return;
            }
            if (song.getGenre() != null && !song.getGenre().isBlank()) {
                genreCount.merge(song.getGenre(), count, Long::sum);
            }
            if (song.getArtistName() != null && !song.getArtistName().isBlank()) {
                artistCount.merge(song.getArtistName(), count, Long::sum);
            }
        });

        vo.setTopGenres(topN(genreCount, TOP_LIMIT));
        vo.setTopArtists(topN(artistCount, TOP_LIMIT));

        List<Map<String, Object>> topSongs = countBySong.entrySet().stream()
                .sorted(Map.Entry.<Long, Long>comparingByValue().reversed())
                .limit(TOP_LIMIT)
                .map(e -> {
                    SongVO song = songs.get(e.getKey());
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("songId", e.getKey());
                    row.put("title", song == null ? ("#" + e.getKey()) : song.getTitle());
                    row.put("artistName", song == null ? null : song.getArtistName());
                    row.put("count", e.getValue());
                    row.put("minutes", secondsBySong.getOrDefault(e.getKey(), 0L) / 60);
                    return row;
                }).toList();
        vo.setTopSongs(topSongs);

        // 每日分布：按天填充（没有播放的补 0）
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        Map<String, long[]> daily = new LinkedHashMap<>();
        for (int i = 0; i < days; i++) {
            daily.put(start.plusDays(i).toString(), new long[]{0, 0});
        }
        for (PlayHistory r : records) {
            if (r.getCreateTime() == null) {
                continue;
            }
            long[] slot = daily.get(r.getCreateTime().toLocalDate().toString());
            if (slot == null) {
                continue;
            }
            slot[0] += 1;
            slot[1] += r.getPlayDuration() == null ? 0 : r.getPlayDuration();
        }
        List<Map<String, Object>> dailyList = new ArrayList<>();
        daily.forEach((day, slot) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", day);
            row.put("count", slot[0]);
            row.put("minutes", slot[1] / 60);
            dailyList.add(row);
        });
        vo.setDaily(dailyList);
        return vo;
    }

    @Override
    public List<Map<String, Object>> history(Long userId, int limit) {
        int max = Math.max(1, Math.min(limit, 52));
        List<RecListenReport> rows = selectReports(userId, max);
        if (rows.isEmpty()) {
            // 首次查看：补算上一个自然周，避免「往期周报」永远是空的
            snapshotWeek(userId, LocalDate.now().minusWeeks(1));
            rows = selectReports(userId, max);
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (RecListenReport row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("weekStart", row.getWeekStart() == null ? null : row.getWeekStart().toString());
            item.put("weekEnd", row.getWeekEnd() == null ? null : row.getWeekEnd().toString());
            item.put("playCount", row.getPlayCount());
            item.put("completedCount", row.getCompletedCount());
            item.put("totalMinutes", row.getTotalSeconds() == null ? 0L : row.getTotalSeconds() / 60);
            item.put("uniqueSongs", row.getUniqueSongs());
            item.put("uniqueArtists", row.getUniqueArtists());
            item.put("topGenre", row.getTopGenre());
            item.put("topSongId", row.getTopSongId());
            list.add(item);
        }
        return list;
    }

    private List<RecListenReport> selectReports(Long userId, int max) {
        return recListenReportMapper.selectList(new LambdaQueryWrapper<RecListenReport>()
                .eq(RecListenReport::getUserId, userId)
                .orderByDesc(RecListenReport::getWeekStart)
                .last("limit " + max));
    }

    /** 把某个自然周的周报 upsert 成快照（同一周重复生成只更新，不新增） */
    private void persistSnapshot(Long userId, WeeklyReportVO vo) {
        try {
            LocalDate start = LocalDate.parse(vo.getStartDate());
            RecListenReport row = recListenReportMapper.selectOne(new LambdaQueryWrapper<RecListenReport>()
                    .eq(RecListenReport::getUserId, userId)
                    .eq(RecListenReport::getWeekStart, start)
                    .last("limit 1"));
            if (row == null) {
                row = new RecListenReport();
                row.setUserId(userId);
                row.setWeekStart(start);
            }
            row.setWeekEnd(LocalDate.parse(vo.getEndDate()));
            row.setPlayCount((int) vo.getPlayCount());
            row.setCompletedCount((int) vo.getCompletedCount());
            row.setTotalSeconds(vo.getTotalSeconds());
            row.setUniqueSongs((int) vo.getUniqueSongs());
            row.setUniqueArtists((int) vo.getUniqueArtists());
            if (!vo.getTopSongs().isEmpty()) {
                Object songId = vo.getTopSongs().get(0).get("songId");
                if (songId instanceof Number n) {
                    row.setTopSongId(n.longValue());
                    row.setTopArtistId(artistIdOf(n.longValue()));
                }
            }
            if (!vo.getTopGenres().isEmpty()) {
                Object name = vo.getTopGenres().get(0).get("name");
                row.setTopGenre(name == null ? null : name.toString());
            }
            row.setSummaryJson(JsonUtils.toJson(vo));
            if (row.getId() == null) {
                recListenReportMapper.insert(row);
            } else {
                recListenReportMapper.updateById(row);
            }
        } catch (Exception e) {
            // 快照失败不影响周报正常返回
            log.warn("[周报] 快照写入失败 userId={}：{}", userId, e.getMessage());
        }
    }

    /** 取歌曲的歌手ID；曲库不可用时返回 null，不影响快照写入 */
    private Long artistIdOf(Long songId) {
        try {
            return musicGateway.songs(List.of(songId)).stream()
                    .findFirst()
                    .map(SongVO::getArtistId)
                    .orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- 成就

    @Override
    public List<AchievementVO> achievements(Long userId) {
        ensureDefinitions();
        Map<String, Long> metrics = metrics(userId);
        List<Achievement> definitions = achievementMapper.selectList(new LambdaQueryWrapper<Achievement>()
                .eq(Achievement::getEnabled, true)
                .orderByAsc(Achievement::getSortNo));
        Map<Long, UserAchievement> unlocked = userAchievementMapper.selectList(
                        new LambdaQueryWrapper<UserAchievement>().eq(UserAchievement::getUserId, userId))
                .stream().collect(Collectors.toMap(UserAchievement::getAchievementId, u -> u, (a, b) -> a));

        List<AchievementVO> result = new ArrayList<>();
        for (Achievement definition : definitions) {
            long current = metrics.getOrDefault(definition.getMetric(), 0L);
            long threshold = definition.getThreshold() == null ? 0 : definition.getThreshold();
            UserAchievement record = unlocked.get(definition.getId());
            if (record == null && current >= threshold) {
                // 达标即解锁（唯一索引兜底并发）
                UserAchievement insert = new UserAchievement();
                insert.setUserId(userId);
                insert.setAchievementId(definition.getId());
                insert.setUnlockedAt(LocalDateTime.now());
                try {
                    userAchievementMapper.insert(insert);
                    record = insert;
                    log.info("[成就] 用户 {} 解锁成就 {}（{}）", userId, definition.getCode(), definition.getName());
                } catch (Exception e) {
                    record = userAchievementMapper.selectOne(new LambdaQueryWrapper<UserAchievement>()
                            .eq(UserAchievement::getUserId, userId)
                            .eq(UserAchievement::getAchievementId, definition.getId())
                            .last("limit 1"));
                }
            }
            AchievementVO vo = new AchievementVO();
            vo.setId(definition.getId());
            vo.setCode(definition.getCode());
            vo.setName(definition.getName());
            vo.setDescription(definition.getDescription());
            vo.setIcon(definition.getIcon());
            vo.setMetric(definition.getMetric());
            vo.setThreshold(threshold);
            vo.setProgress(Math.min(current, Math.max(threshold, 1)));
            vo.setUnlocked(record != null);
            vo.setUnlockedAt(record == null ? null : record.getUnlockedAt());
            result.add(vo);
        }
        return result;
    }

    /** 各口径的当前值 */
    private Map<String, Long> metrics(Long userId) {
        long playCount = playHistoryMapper.selectCount(new LambdaQueryWrapper<PlayHistory>()
                .eq(PlayHistory::getUserId, userId).eq(PlayHistory::getActionType, "PLAY"));
        List<PlayHistory> histories = playHistoryMapper.selectList(new LambdaQueryWrapper<PlayHistory>()
                .eq(PlayHistory::getUserId, userId).eq(PlayHistory::getActionType, "PLAY")
                .select(PlayHistory::getSongId, PlayHistory::getPlayDuration));
        long seconds = histories.stream().mapToLong(h -> h.getPlayDuration() == null ? 0 : h.getPlayDuration()).sum();
        Long favorites = favoriteMapper.selectCount(new LambdaQueryWrapper<Favorite>().eq(Favorite::getUserId, userId));
        Long comments = commentMapper.selectCount(new LambdaQueryWrapper<Comment>().eq(Comment::getUserId, userId));

        Set<Long> songIds = histories.stream().map(PlayHistory::getSongId).collect(Collectors.toSet());
        Map<Long, SongVO> songs = loadSongs(songIds);
        long genres = songs.values().stream().map(SongVO::getGenre)
                .filter(g -> g != null && !g.isBlank()).distinct().count();
        long artists = songs.values().stream().map(SongVO::getArtistId)
                .filter(java.util.Objects::nonNull).distinct().count();

        Map<String, Long> metrics = new LinkedHashMap<>();
        metrics.put("PLAY_COUNT", playCount);
        metrics.put("LISTEN_MINUTES", seconds / 60);
        metrics.put("FAVORITE_COUNT", favorites == null ? 0 : favorites);
        metrics.put("COMMENT_COUNT", comments == null ? 0 : comments);
        metrics.put("GENRE_COUNT", genres);
        metrics.put("ARTIST_COUNT", artists);
        return metrics;
    }

    /** 首次访问时补齐成就定义（幂等，避免依赖手工种子数据） */
    private void ensureDefinitions() {
        Long count = achievementMapper.selectCount(null);
        if (count != null && count > 0) {
            return;
        }
        List<Achievement> seeds = List.of(
                seed("FIRST_PLAY", "初来乍到", "完成第一次播放", "play", "PLAY_COUNT", 1L, 1),
                seed("PLAY_100", "音乐常客", "累计播放 100 次", "headphones", "PLAY_COUNT", 100L, 2),
                seed("MINUTES_600", "深夜听众", "累计收听 600 分钟", "clock", "LISTEN_MINUTES", 600L, 3),
                seed("GENRE_5", "百变口味", "听过 5 种曲风", "disc", "GENRE_COUNT", 5L, 4),
                seed("ARTIST_10", "歌手追随者", "听过 10 位歌手", "star", "ARTIST_COUNT", 10L, 5),
                seed("FAVORITE_20", "收藏家", "收藏 20 首歌曲", "heart", "FAVORITE_COUNT", 20L, 6),
                seed("COMMENT_10", "短评手", "发表 10 条乐评", "message", "COMMENT_COUNT", 10L, 7));
        for (Achievement a : seeds) {
            try {
                achievementMapper.insert(a);
            } catch (Exception e) {
                log.warn("[成就] 初始化定义失败 code={}：{}", a.getCode(), e.getMessage());
            }
        }
        log.info("[成就] 已初始化 {} 条成就定义", seeds.size());
    }

    private Achievement seed(String code, String name, String description, String icon,
                             String metric, long threshold, int sortNo) {
        Achievement a = new Achievement();
        a.setCode(code);
        a.setName(name);
        a.setDescription(description);
        a.setIcon(icon);
        a.setMetric(metric);
        a.setThreshold(threshold);
        a.setSortNo(sortNo);
        a.setEnabled(true);
        return a;
    }

    private Map<Long, SongVO> loadSongs(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        List<Long> list = new ArrayList<>(ids);
        List<SongVO> songs = new ArrayList<>();
        int batch = 50;
        for (int i = 0; i < list.size() && i < 500; i += batch) {
            List<Long> chunk = list.subList(i, Math.min(i + batch, list.size()));
            try {
                songs.addAll(musicGateway.songs(chunk));
            } catch (Exception e) {
                log.warn("[听歌报告] 批量取歌失败 size={}：{}", chunk.size(), e.getMessage());
            }
        }
        return songs.stream().collect(Collectors.toMap(SongVO::getId, s -> s, (a, b) -> a));
    }

    private List<Map<String, Object>> topN(Map<String, Long> source, int limit) {
        return source.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
                .limit(limit)
                .map(e -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", e.getKey());
                    row.put("count", e.getValue());
                    return row;
                }).toList();
    }
}
