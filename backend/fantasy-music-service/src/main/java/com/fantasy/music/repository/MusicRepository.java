package com.fantasy.music.repository;

import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.model.AlbumVO;
import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.util.JsonUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 曲库 Redis 仓储：音乐信息（歌曲/歌手/专辑/歌词/榜单）全部存储于 Redis。
 */
@Slf4j
@Repository
@RequiredArgsConstructor
public class MusicRepository {

    private final StringRedisTemplate redis;

    // ---------------------------------------------------------------- 歌曲

    public Optional<SongVO> findSong(Long id) {
        String json = redis.opsForValue().get(RedisKeys.song(id));
        return StringUtils.hasText(json) ? Optional.of(JsonUtils.fromJson(json, SongVO.class)) : Optional.empty();
    }

    public List<SongVO> findSongs(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<String> keys = ids.stream().map(RedisKeys::song).toList();
        List<String> values = redis.opsForValue().multiGet(keys);
        Map<Long, SongVO> map = new HashMap<>();
        if (values != null) {
            for (String json : values) {
                if (StringUtils.hasText(json)) {
                    SongVO song = JsonUtils.fromJson(json, SongVO.class);
                    map.put(song.getId(), song);
                }
            }
        }
        List<SongVO> result = new ArrayList<>();
        for (Long id : ids) {
            SongVO song = map.get(id);
            if (song != null) {
                result.add(song);
            }
        }
        return result;
    }

    public List<SongVO> allSongs() {
        Set<String> ids = redis.opsForSet().members(RedisKeys.SONG_IDS);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Long> longIds = ids.stream().map(Long::valueOf).collect(Collectors.toList());
        return findSongs(longIds);
    }

    public List<SongVO> topByPlay(int limit) {
        return readRank(RedisKeys.RANK_PLAY, limit);
    }

    public List<SongVO> topNew(int limit) {
        return readRank(RedisKeys.RANK_NEW, limit);
    }

    private List<SongVO> readRank(String key, int limit) {
        Set<ZSetOperations.TypedTuple<String>> tuples =
                redis.opsForZSet().reverseRangeWithScores(key, 0, Math.max(limit - 1, 0));
        if (tuples == null || tuples.isEmpty()) {
            return List.of();
        }
        List<Long> ids = tuples.stream().map(t -> Long.valueOf(t.getValue())).toList();
        Map<Long, Long> scores = tuples.stream()
                .collect(Collectors.toMap(t -> Long.valueOf(t.getValue()),
                        t -> t.getScore() == null ? 0L : t.getScore().longValue()));
        List<SongVO> songs = findSongs(ids);
        songs.forEach(s -> {
            Long score = scores.get(s.getId());
            if (score != null) {
                s.setPlayCount(score);
            }
        });
        return songs;
    }

    public List<SongVO> byGenre(String genre, int limit) {
        Set<String> ids = redis.opsForSet().members(RedisKeys.genre(genre));
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> scores = playScores(ids);
        List<SongVO> songs = findSongs(ids.stream().map(Long::valueOf).toList());
        songs.forEach(s -> s.setPlayCount(scores.getOrDefault(s.getId(), s.getPlayCount())));
        songs.sort(Comparator.comparingLong((SongVO s) -> s.getPlayCount() == null ? 0 : s.getPlayCount()).reversed());
        return limit > 0 && songs.size() > limit ? songs.subList(0, limit) : songs;
    }

    public List<SongVO> byArtist(Long artistId, int limit) {
        Set<String> ids = redis.opsForSet().members(RedisKeys.PREFIX + "music:artist:" + artistId + ":songs");
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> scores = playScores(ids);
        List<SongVO> songs = findSongs(ids.stream().map(Long::valueOf).toList());
        songs.forEach(s -> s.setPlayCount(scores.getOrDefault(s.getId(), s.getPlayCount())));
        songs.sort(Comparator.comparingLong((SongVO s) -> s.getPlayCount() == null ? 0 : s.getPlayCount()).reversed());
        return limit > 0 && songs.size() > limit ? songs.subList(0, limit) : songs;
    }

    public List<SongVO> byAlbum(Long albumId) {
        Set<String> ids = redis.opsForSet().members(RedisKeys.PREFIX + "music:album:" + albumId + ":songs");
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<SongVO> songs = findSongs(ids.stream().map(Long::valueOf).toList());
        songs.sort(Comparator.comparingInt((SongVO s) -> s.getTrackNo() == null ? 0 : s.getTrackNo()));
        return songs;
    }

    public void incrementPlay(Long songId) {
        redis.opsForZSet().incrementScore(RedisKeys.RANK_PLAY, String.valueOf(songId), 1);
    }

    public Long playCount(Long songId) {
        Double score = redis.opsForZSet().score(RedisKeys.RANK_PLAY, String.valueOf(songId));
        return score == null ? null : score.longValue();
    }

    private Map<Long, Long> playScores(Collection<String> ids) {
        Map<Long, Long> scores = new HashMap<>();
        for (String id : ids) {
            Double score = redis.opsForZSet().score(RedisKeys.RANK_PLAY, id);
            if (score != null) {
                scores.put(Long.valueOf(id), score.longValue());
            }
        }
        return scores;
    }

    // ---------------------------------------------------------------- 歌手 / 专辑

    public Optional<ArtistVO> findArtist(Long id) {
        String json = redis.opsForValue().get(RedisKeys.artist(id));
        return StringUtils.hasText(json) ? Optional.of(JsonUtils.fromJson(json, ArtistVO.class)) : Optional.empty();
    }

    public List<ArtistVO> allArtists() {
        return readModels(RedisKeys.ARTIST_IDS, RedisKeys::artist, ArtistVO.class);
    }

    public List<ArtistVO> hotArtists(int limit) {
        List<ArtistVO> artists = allArtists();
        artists.sort(Comparator.comparingLong((ArtistVO a) -> a.getFollowerCount() == null ? 0 : a.getFollowerCount()).reversed());
        return limit > 0 && artists.size() > limit ? artists.subList(0, limit) : artists;
    }

    public Optional<AlbumVO> findAlbum(Long id) {
        String json = redis.opsForValue().get(RedisKeys.album(id));
        return StringUtils.hasText(json) ? Optional.of(JsonUtils.fromJson(json, AlbumVO.class)) : Optional.empty();
    }

    public List<AlbumVO> allAlbums() {
        return readModels(RedisKeys.ALBUM_IDS, RedisKeys::album, AlbumVO.class);
    }

    public List<AlbumVO> albumsByArtist(Long artistId) {
        return allAlbums().stream()
                .filter(a -> artistId.equals(a.getArtistId()))
                .sorted(Comparator.comparing((AlbumVO a) -> a.getReleaseDate() == null ? "" : a.getReleaseDate()).reversed())
                .toList();
    }

    private <T> List<T> readModels(String indexKey, Function<Long, String> keyFn, Class<T> clazz) {
        Set<String> ids = redis.opsForSet().members(indexKey);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<String> keys = ids.stream().map(i -> keyFn.apply(Long.valueOf(i))).toList();
        List<String> values = redis.opsForValue().multiGet(keys);
        List<T> list = new ArrayList<>();
        if (values != null) {
            for (String json : values) {
                if (StringUtils.hasText(json)) {
                    list.add(JsonUtils.fromJson(json, clazz));
                }
            }
        }
        return list;
    }

    // ---------------------------------------------------------------- 歌词 / 流派 / 首页

    public Optional<String> findLyric(Long songId) {
        String lyric = redis.opsForValue().get(RedisKeys.lyric(songId));
        return StringUtils.hasText(lyric) ? Optional.of(lyric) : Optional.empty();
    }

    public List<String> genres() {
        Set<String> genres = redis.opsForSet().members(RedisKeys.GENRES);
        return genres == null ? List.of() : new ArrayList<>(genres);
    }

    public List<SongVO> banners() {
        String key = RedisKeys.PREFIX + "music:home:banners";
        List<String> ids = redis.opsForList().range(key, 0, -1);
        if (ids == null || ids.isEmpty()) {
            return topByPlay(3);
        }
        return findSongs(ids.stream().map(Long::valueOf).toList());
    }

    public List<String> hotKeywords(int limit) {
        Set<String> keywords = redis.opsForZSet().reverseRange(RedisKeys.HOT_KEYWORDS, 0, Math.max(limit - 1, 0));
        return keywords == null ? List.of() : new ArrayList<>(keywords);
    }

    public void recordKeyword(String keyword) {
        if (StringUtils.hasText(keyword)) {
            redis.opsForZSet().incrementScore(RedisKeys.HOT_KEYWORDS, keyword.trim(), 1);
        }
    }

    // ---------------------------------------------------------------- 种子数据写入

    public boolean isSeeded() {
        return Boolean.TRUE.equals(redis.hasKey(RedisKeys.SEED_FLAG));
    }

    public void clearAll() {
        Set<String> keys = redis.keys(RedisKeys.PREFIX + "*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    public void saveCatalog(List<ArtistVO> artists, List<AlbumVO> albums, List<SongVO> songs,
                            Map<Long, String> lyrics, List<Long> bannerIds, List<String> hotKeywords) {
        if (songs.isEmpty()) {
            log.warn("[曲库] 种子数据为空，跳过导入");
            return;
        }
        for (ArtistVO artist : artists) {
            redis.opsForValue().set(RedisKeys.artist(artist.getId()), JsonUtils.toJson(artist));
            redis.opsForSet().add(RedisKeys.ARTIST_IDS, String.valueOf(artist.getId()));
        }
        for (AlbumVO album : albums) {
            redis.opsForValue().set(RedisKeys.album(album.getId()), JsonUtils.toJson(album));
            redis.opsForSet().add(RedisKeys.ALBUM_IDS, String.valueOf(album.getId()));
        }
        Set<String> genreSet = new LinkedHashSet<>();
        for (SongVO song : songs) {
            redis.opsForValue().set(RedisKeys.song(song.getId()), JsonUtils.toJson(song));
            redis.opsForSet().add(RedisKeys.SONG_IDS, String.valueOf(song.getId()));
            redis.opsForZSet().add(RedisKeys.RANK_PLAY, String.valueOf(song.getId()),
                    song.getPlayCount() == null ? 0 : song.getPlayCount());
            long releaseScore = song.getReleaseDate() == null ? 0 : java.time.LocalDate
                    .parse(song.getReleaseDate()).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond();
            redis.opsForZSet().add(RedisKeys.RANK_NEW, String.valueOf(song.getId()), releaseScore);
            if (song.getGenre() != null) {
                redis.opsForSet().add(RedisKeys.genre(song.getGenre()), String.valueOf(song.getId()));
                genreSet.add(song.getGenre());
            }
            if (song.getArtistId() != null) {
                redis.opsForSet().add(RedisKeys.PREFIX + "music:artist:" + song.getArtistId() + ":songs",
                        String.valueOf(song.getId()));
            }
            if (song.getAlbumId() != null) {
                redis.opsForSet().add(RedisKeys.PREFIX + "music:album:" + song.getAlbumId() + ":songs",
                        String.valueOf(song.getId()));
            }
            String lyric = lyrics.get(song.getId());
            if (StringUtils.hasText(lyric)) {
                redis.opsForValue().set(RedisKeys.lyric(song.getId()), lyric);
            }
        }
        for (String genre : genreSet) {
            redis.opsForSet().add(RedisKeys.GENRES, genre);
        }
        if (bannerIds != null && !bannerIds.isEmpty()) {
            redis.delete(RedisKeys.PREFIX + "music:home:banners");
            redis.opsForList().rightPushAll(RedisKeys.PREFIX + "music:home:banners",
                    bannerIds.stream().map(String::valueOf).toList());
        }
        if (hotKeywords != null) {
            for (String keyword : hotKeywords) {
                redis.opsForZSet().add(RedisKeys.HOT_KEYWORDS, keyword, 100);
            }
        }
        redis.opsForValue().set(RedisKeys.SEED_FLAG, String.valueOf(System.currentTimeMillis()), 365, TimeUnit.DAYS);
        log.info("[曲库] 种子数据导入完成：歌手 {} 位 / 专辑 {} 张 / 歌曲 {} 首", artists.size(), albums.size(), songs.size());
    }
}
