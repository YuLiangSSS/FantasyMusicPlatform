package com.fantasy.music.service.impl;

import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.AlbumVO;
import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.music.client.UserClient;
import com.fantasy.music.service.AdService;
import com.fantasy.music.service.SongPurchaseService;
import com.fantasy.music.dto.AlbumDetail;
import com.fantasy.music.dto.ArtistDetail;
import com.fantasy.music.dto.HomeResponse;
import com.fantasy.music.dto.SearchResult;
import com.fantasy.music.repository.MusicRepository;
import com.fantasy.music.service.MusicService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class MusicServiceImpl implements MusicService {

    private final MusicRepository repository;
    private final UserClient userClient;
    private final SongPurchaseService purchaseService;
    private final AdService adService;
    private final com.fantasy.music.mapper.MusicLyricMapper lyricMapper;
    private final org.springframework.data.redis.core.StringRedisTemplate redis;

    // ---------------------------------------------------------------- SVC-02 标签 / 分类检索（新增）

    @Override
    public List<SongVO> songsByTag(String tag, int limit) {
        if (!StringUtils.hasText(tag)) {
            return List.of();
        }
        String needle = tag.trim();
        int max = Math.max(1, Math.min(limit, 200));

        // 优先走标签索引（发布时维护的 Set），命中就直接批量取歌，避免全量扫描
        Set<String> indexed = redis.opsForSet().members(RedisKeys.tag(needle));
        if (indexed != null && !indexed.isEmpty()) {
            List<Long> ids = indexed.stream()
                    .map(Long::valueOf)
                    .toList();
            List<SongVO> songs = repository.findSongs(ids).stream()
                    .sorted(Comparator.comparingLong((SongVO s) -> s.getPlayCount() == null ? 0L : s.getPlayCount())
                            .reversed())
                    .limit(max)
                    .toList();
            if (!songs.isEmpty()) {
                return overlayPlayCount(songs);
            }
        }

        // 索引缺失（老数据 / Redis 刚被清空）时回落到全量匹配，行为与之前一致
        return overlayPlayCount(repository.allSongs().stream()
                .filter(song -> song.getTags() != null && song.getTags().stream().anyMatch(needle::equals))
                .sorted(Comparator.comparingLong((SongVO s) -> s.getPlayCount() == null ? 0L : s.getPlayCount()).reversed())
                .limit(max)
                .toList());
    }

    @Override
    public List<SongVO> songsByCategory(String categoryName, int limit) {
        if (!StringUtils.hasText(categoryName)) {
            return List.of();
        }
        int max = Math.max(1, Math.min(limit, 200));
        return overlayPlayCount(repository.byGenre(categoryName.trim(), max));
    }

    @Override
    public HomeResponse home() {
        HomeResponse response = new HomeResponse();
        response.setBanners(repository.banners());
        List<SongVO> hot = repository.topByPlay(12);
        response.setHotSongs(overlayPlayCount(hot));
        response.setNewSongs(overlayPlayCount(repository.topNew(12)));
        response.setGenres(repository.genres());
        response.setArtists(repository.hotArtists(8));
        List<AlbumVO> albums = new ArrayList<>(repository.allAlbums());
        albums.sort(Comparator.comparing((AlbumVO a) -> a.getReleaseDate() == null ? "" : a.getReleaseDate()).reversed());
        response.setAlbums(albums.size() > 8 ? albums.subList(0, 8) : albums);
        response.setHotKeywords(repository.hotKeywords(8));
        return response;
    }

    @Override
    public PageResult<SongVO> songs(String genre, int page, int size) {
        List<SongVO> all = StringUtils.hasText(genre) ? repository.byGenre(genre, 0) : repository.topByPlay(1000);
        return paginate(overlayPlayCount(all), page, size);
    }

    @Override
    public SongVO song(Long id) {
        SongVO song = repository.findSong(id)
                .orElseThrow(() -> BizException.of(ErrorCode.SONG_NOT_FOUND));
        Long play = repository.playCount(id);
        if (play != null) {
            song.setPlayCount(play);
        }
        return song;
    }

    @Override
    public List<SongVO> songsByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return overlayPlayCount(repository.findSongs(ids));
    }

    @Override
    public List<SongVO> hotSongs(int limit) {
        return overlayPlayCount(repository.topByPlay(clamp(limit, 1, 100)));
    }

    @Override
    public List<SongVO> newSongs(int limit) {
        return overlayPlayCount(repository.topNew(clamp(limit, 1, 100)));
    }

    @Override
    public List<SongVO> relatedSongs(Long id, int limit) {
        SongVO song = song(id);
        List<SongVO> sameGenre = StringUtils.hasText(song.getGenre())
                ? repository.byGenre(song.getGenre(), 0) : List.of();
        List<SongVO> result = new ArrayList<>();
        for (SongVO s : sameGenre) {
            if (!s.getId().equals(id)) {
                result.add(s);
            }
            if (result.size() >= limit) {
                break;
            }
        }
        if (result.size() < limit) {
            for (SongVO s : repository.topByPlay(50)) {
                if (!s.getId().equals(id) && result.stream().noneMatch(r -> r.getId().equals(s.getId()))) {
                    result.add(s);
                }
                if (result.size() >= limit) {
                    break;
                }
            }
        }
        return overlayPlayCount(result);
    }

    @Override
    public SearchResult search(String keyword, String type, int page, int size) {
        SearchResult result = new SearchResult();
        String kw = keyword == null ? "" : keyword.trim();
        result.setKeyword(kw);
        result.setType(StringUtils.hasText(type) ? type : "all");
        result.setPage(Math.max(page, 1));
        result.setSize(clamp(size, 1, 50));
        if (!StringUtils.hasText(kw)) {
            return result;
        }
        repository.recordKeyword(kw);
        String needle = kw.toLowerCase(Locale.ROOT);

        boolean wantSong = !"artist".equals(type) && !"album".equals(type);
        boolean wantArtist = !"song".equals(type) && !"album".equals(type);
        boolean wantAlbum = !"song".equals(type) && !"artist".equals(type);

        if (wantSong) {
            List<SongVO> songs = repository.allSongs().stream()
                    .filter(s -> matchSong(s, needle))
                    .sorted(Comparator.comparingLong((SongVO s) -> s.getPlayCount() == null ? 0 : s.getPlayCount()).reversed())
                    .toList();
            if ("song".equals(type)) {
                PageResult<SongVO> p = paginate(overlayPlayCount(songs), page, size);
                result.setSongs(p.getRecords());
                result.setTotal(p.getTotal());
                return result;
            }
            List<SongVO> limited = songs.size() > 24 ? songs.subList(0, 24) : songs;
            result.setSongs(overlayPlayCount(limited));
            result.setTotal(songs.size());
        }
        if (wantArtist) {
            List<ArtistVO> artists = repository.allArtists().stream()
                    .filter(a -> matchArtist(a, needle))
                    .sorted(Comparator.comparingLong((ArtistVO a) -> a.getFollowerCount() == null ? 0 : a.getFollowerCount()).reversed())
                    .toList();
            if ("artist".equals(type)) {
                PageResult<ArtistVO> p = paginate(artists, page, size);
                result.setArtists(p.getRecords());
                result.setTotal(p.getTotal());
                return result;
            }
            result.setArtists(artists.size() > 6 ? artists.subList(0, 6) : artists);
        }
        if (wantAlbum) {
            List<AlbumVO> albums = repository.allAlbums().stream()
                    .filter(a -> matchAlbum(a, needle))
                    .sorted(Comparator.comparing((AlbumVO a) -> a.getReleaseDate() == null ? "" : a.getReleaseDate()).reversed())
                    .toList();
            if ("album".equals(type)) {
                PageResult<AlbumVO> p = paginate(albums, page, size);
                result.setAlbums(p.getRecords());
                result.setTotal(p.getTotal());
                return result;
            }
            result.setAlbums(albums.size() > 6 ? albums.subList(0, 6) : albums);
        }
        return result;
    }

    @Override
    public List<String> hotKeywords() {
        return repository.hotKeywords(10);
    }

    @Override
    public List<String> suggest(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return List.of();
        }
        String needle = keyword.trim().toLowerCase(Locale.ROOT);
        Set<String> suggestions = new LinkedHashSet<>();
        repository.allSongs().stream()
                .filter(s -> matchSong(s, needle))
                .sorted(Comparator.comparingLong((SongVO s) -> s.getPlayCount() == null ? 0 : s.getPlayCount()).reversed())
                .forEach(s -> suggestions.add(s.getTitle()));
        repository.allArtists().stream()
                .filter(a -> matchArtist(a, needle))
                .forEach(a -> suggestions.add(a.getName()));
        return suggestions.stream().limit(8).toList();
    }

    @Override
    public List<ArtistVO> artists(int page, int size, String genre) {
        List<ArtistVO> artists = repository.allArtists().stream()
                .filter(a -> !StringUtils.hasText(genre) || genre.equals(a.getGenre()))
                .sorted(Comparator.comparingLong((ArtistVO a) -> a.getFollowerCount() == null ? 0 : a.getFollowerCount()).reversed())
                .toList();
        return paginate(artists, page, size).getRecords();
    }

    @Override
    public ArtistDetail artistDetail(Long id) {
        ArtistDetail detail = new ArtistDetail();
        detail.setArtist(repository.findArtist(id)
                .orElseThrow(() -> BizException.of(ErrorCode.ARTIST_NOT_FOUND)));
        detail.setHotSongs(repository.byArtist(id, 12));
        detail.setAlbums(repository.albumsByArtist(id));
        return detail;
    }

    @Override
    public AlbumDetail albumDetail(Long id) {
        AlbumDetail detail = new AlbumDetail();
        detail.setAlbum(repository.findAlbum(id)
                .orElseThrow(() -> BizException.of(ErrorCode.ALBUM_NOT_FOUND)));
        detail.setSongs(repository.byAlbum(id));
        return detail;
    }

    @Override
    public String lyric(Long id) {
        SongVO song = song(id);
        String lyric = repository.findLyric(song.getId()).orElse("");
        // Redis 被重建 / 曲库导入未带歌词时回落 MySQL，并回填缓存，避免歌词“凭空消失”
        if (!org.springframework.util.StringUtils.hasText(lyric)) {
            com.fantasy.music.entity.MusicLyric row = lyricMapper.selectOne(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.fantasy.music.entity.MusicLyric>()
                            .eq(com.fantasy.music.entity.MusicLyric::getSongId, song.getId())
                            .last("limit 1"));
            if (row != null && org.springframework.util.StringUtils.hasText(row.getContent())) {
                lyric = row.getContent();
                redis.opsForValue().set(RedisKeys.lyric(song.getId()), lyric);
            }
        }
        // 兼容历史数据里存成字面量 \n 的歌词（导入时未转义），否则前端无法按行解析
        lyric = lyric.replace("\\r", "").replace("\\n", "\n");
        return lyric;
    }

    @Override
    public long recordPlay(Long id, Long userId) {
        SongVO song = song(id);
        // 播放量防刷（SRS BR-15）：同一用户同一首歌 5 分钟内重复上报只计一次
        if (userId != null && !acquirePlayDedup(userId, id)) {
            Long cached = repository.playCount(id);
            return cached == null ? 0 : cached;
        }
        if (userId != null) {
            trackPlayRate(userId);
        }
        repository.incrementPlay(id);
        // 创作者看板每日播放趋势（SRS CRE-01）：只统计去重后的有效播放
        trackCreatorDailyPlay(song.getArtistId());
        Long count = repository.playCount(id);
        return count == null ? 0 : count;
    }

    /** 按歌手 + 日期累加播放次数，保留 120 天供看板 7/30/90 天趋势读取 */
    private void trackCreatorDailyPlay(Long singerId) {
        if (singerId == null) {
            return;
        }
        try {
            String key = RedisKeys.creatorPlayDay(singerId, java.time.LocalDate.now().toString());
            redis.opsForValue().increment(key);
            redis.expire(key, java.time.Duration.ofDays(120));
        } catch (Exception e) {
            log.warn("[创作者看板] 每日播放计数失败 singerId={}：{}", singerId, e.getMessage());
        }
    }

    /** 5 分钟内的重复上报不计数；返回 true 表示本次应计数 */
    private boolean acquirePlayDedup(Long userId, Long songId) {
        try {
            Boolean first = redis.opsForValue().setIfAbsent(RedisKeys.playDedup(userId, songId), "1",
                    java.time.Duration.ofSeconds(PLAY_DEDUP_SECONDS));
            return Boolean.TRUE.equals(first);
        } catch (Exception e) {
            log.warn("[播放防刷] 去重标记写入失败，按计数处理 userId={} songId={}：{}", userId, songId, e.getMessage());
            return true;
        }
    }

    /** 异常频次检测：单用户每分钟上报超过阈值时记风控集合（只提示，不阻断播放） */
    private void trackPlayRate(Long userId) {
        try {
            String key = RedisKeys.playRate(userId);
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, java.time.Duration.ofMinutes(1));
            }
            if (count != null && count > PLAY_RATE_LIMIT_PER_MINUTE) {
                redis.opsForZSet().add(RedisKeys.RISK_USERS, String.valueOf(userId),
                        java.time.Instant.now().getEpochSecond());
                log.warn("[播放防刷] 用户 {} 一分钟内上报 {} 次，已记入风控集合", userId, count);
            }
        } catch (Exception e) {
            log.warn("[播放防刷] 频次统计失败 userId={}：{}", userId, e.getMessage());
        }
    }

    /** 播放去重窗口：同一用户同一首歌 5 分钟内只计一次（SRS BR-15） */
    private static final int PLAY_DEDUP_SECONDS = 300;

    /** 单用户每分钟播放上报阈值，超过记入风控集合（只提示不阻断） */
    private static final long PLAY_RATE_LIMIT_PER_MINUTE = 60;

    /** 试听片段固定 30 秒（SVC-03 试听片段签发） */
    private static final int PREVIEW_SECONDS = 30;

    @Override
    public Map<String, Object> playWithRights(Long id, Long userId) {
        SongVO song = song(id);
        long playCount = recordPlay(id, userId);
        int level = song.getSongLevel() == null ? 0 : song.getSongLevel();
        long price = song.getPriceCoin() == null ? 0L : song.getPriceCoin();
        boolean vipOnly = level == 1 || level == 2;
        boolean preview = false;
        boolean owned = false;
        boolean adUnlocked = false;
        if (vipOnly) {
            // 未登录 / 查询失败时按非 VIP 处理（fail-safe：宁可少给权益也不放过）
            // 1=普通会员，2=超级会员：SVIP 可听两级，VIP 只能听普通会员级
            preview = activeVipLevel(userId) < level;
            if (preview && userId != null) {
                // 会员歌曲也支持「看广告免费听」：广告解锁后 1 小时内完整播放
                adUnlocked = adService.isUnlocked(userId, id);
                if (adUnlocked) {
                    preview = false;
                }
            }
        } else if (level == 3) {
            // 收费单曲：已购或「看完广告解锁」（1 小时有效）可完整播放，否则仅下发试听片段
            owned = purchaseService.owned(userId, id);
            if (!owned) {
                adUnlocked = adService.isUnlocked(userId, id);
            }
            preview = !owned && !adUnlocked;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("songId", id);
        result.put("playCount", playCount);
        result.put("songLevel", level);
        result.put("priceCoin", price);
        result.put("vipOnly", vipOnly);
        result.put("owned", owned);
        result.put("adUnlocked", adUnlocked);
        result.put("preview", preview);
        int trialSeconds = song.getFreeTrialSeconds() == null ? PREVIEW_SECONDS : song.getFreeTrialSeconds();
        result.put("previewLimit", preview ? Math.max(5, Math.min(trialSeconds, 300)) : null);
        return result;
    }

    /** 查询用户会员等级（0 非会员 / 1 普通 VIP / 2 超级 SVIP），Feign 失败按 0 处理 */
    private int activeVipLevel(Long userId) {
        if (userId == null) {
            return 0;
        }
        try {
            Result<Map<String, Object>> resp = userClient.vipStatus(userId);
            Map<String, Object> data = resp == null ? null : resp.getData();
            if (data == null) {
                return 0;
            }
            Object raw = data.get("vipLevel");
            if (raw instanceof Number number) {
                return number.intValue();
            }
            // 兼容尚未升级的 user-service：只有 vip=true 时按普通会员
            return Boolean.TRUE.equals(data.get("vip")) ? 1 : 0;
        } catch (Exception e) {
            log.warn("[播放权益] 查询会员等级失败，按非会员处理 userId={}", userId, e);
            return 0;
        }
    }

    // ---------------------------------------------------------------- 私有方法

    private List<SongVO> overlayPlayCount(List<SongVO> songs) {
        for (SongVO song : songs) {
            Long play = repository.playCount(song.getId());
            if (play != null) {
                song.setPlayCount(play);
            }
        }
        return songs;
    }

    private boolean matchSong(SongVO s, String needle) {
        return contains(s.getTitle(), needle)
                || contains(s.getArtistName(), needle)
                || contains(s.getAlbumName(), needle)
                || contains(s.getGenre(), needle)
                || contains(s.getPinyin(), needle)
                || contains(s.getInitials(), needle)
                || (s.getTags() != null && s.getTags().stream().anyMatch(t -> contains(t, needle)));
    }

    private boolean matchArtist(ArtistVO a, String needle) {
        return contains(a.getName(), needle) || contains(a.getPinyin(), needle)
                || contains(a.getInitials(), needle) || contains(a.getGenre(), needle);
    }

    private boolean matchAlbum(AlbumVO a, String needle) {
        return contains(a.getTitle(), needle) || contains(a.getArtistName(), needle)
                || contains(a.getPinyin(), needle);
    }

    private boolean contains(String source, String needle) {
        return source != null && source.toLowerCase(Locale.ROOT).replace(" ", "").contains(needle.replace(" ", ""));
    }

    private <T> PageResult<T> paginate(List<T> list, int page, int size) {
        int p = Math.max(page, 1);
        int s = clamp(size, 1, 100);
        int from = (p - 1) * s;
        if (from >= list.size()) {
            return PageResult.of(new ArrayList<>(), list.size(), p, s);
        }
        int to = Math.min(from + s, list.size());
        return PageResult.of(new ArrayList<>(list.subList(from, to)), list.size(), p, s);
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
