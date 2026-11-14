package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.model.AlbumVO;
import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.util.JsonUtils;
import com.fantasy.music.entity.MusicAlbum;
import com.fantasy.music.entity.MusicLyric;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.MusicSongTag;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.mapper.MusicLyricMapper;
import com.fantasy.music.mapper.MusicSongTagMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 曲库索引同步（SVC-02「观看热歌与检索索引数据供给」）。
 *
 * <p>MySQL（{@code music_*}）是后台维护的事实来源，Redis 是对外读取的读模型。
 * 这里把「已发布」的歌曲/歌手/专辑写进 Redis，写法与 {@code MusicRepository.saveCatalog} 完全一致，
 * 因此现有查询、搜索、榜单不要改动就能看到新发布的内容。</p>
 *
 * <p>下架/删除时把对应 Key 与集合成员清掉，读取侧自然查不到。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogIndexService {

    private final StringRedisTemplate redis;
    private final MusicSongTagMapper songTagMapper;
    private final MusicLyricMapper lyricMapper;

    /** 歌曲发布 / 已发布状态下的字段变更：重建歌曲线索 */
    public void syncSong(MusicSong song) {
        if (song == null || song.getId() == null) {
            return;
        }
        Long id = song.getId();
        SongVO vo = new SongVO();
        vo.setId(id);
        vo.setTitle(song.getTitle());
        vo.setSubtitle(song.getSubtitle());
        vo.setArtistId(song.getArtistId());
        vo.setArtistName(song.getArtistName());
        vo.setAlbumId(song.getAlbumId());
        vo.setAlbumName(song.getAlbumName());
        vo.setCoverUrl(song.getCoverUrl());
        vo.setAudioUrl(song.getAudioUrl());
        vo.setDuration(song.getDuration() == null ? 0 : song.getDuration());
        vo.setGenre(song.getGenre());
        vo.setLanguage(song.getLanguage());
        vo.setTags(new ArrayList<>(tagsOf(id)));
        vo.setReleaseDate(song.getReleaseDate() == null ? null : song.getReleaseDate().toString());
        vo.setPlayCount(song.getPlayCount() == null ? 0L : song.getPlayCount());
        vo.setFavoriteCount(song.getFavoriteCount() == null ? 0L : song.getFavoriteCount());
        vo.setTrackNo(song.getTrackNo() == null ? 1 : song.getTrackNo());
        vo.setPinyin(song.getPinyin());
        vo.setInitials(song.getInitials());
        vo.setHasLyric(findLyric(id) != null);
        // 四档级别：0 免费 / 1 会员 / 2 超级会员 / 3 收费单曲（vipOnly 为兼容旧前端的派生字段）
        int level = song.getSongLevel() == null ? 0 : song.getSongLevel();
        vo.setSongLevel(level);
        vo.setPriceCoin(song.getPriceCoin() == null ? 0L : song.getPriceCoin());
        vo.setVipOnly(level == 1 || level == 2);
        vo.setFreeTrialSeconds(song.getFreeTrialSeconds() == null ? 30 : song.getFreeTrialSeconds());

        redis.opsForValue().set(RedisKeys.song(id), JsonUtils.toJson(vo));
        redis.opsForSet().add(RedisKeys.SONG_IDS, String.valueOf(id));
        redis.opsForZSet().add(RedisKeys.RANK_PLAY, String.valueOf(id), vo.getPlayCount());
        redis.opsForZSet().add(RedisKeys.RANK_NEW, String.valueOf(id), releaseScore(song.getReleaseDate()));

        if (StringUtils.hasText(song.getGenre())) {
            redis.opsForSet().add(RedisKeys.genre(song.getGenre()), String.valueOf(id));
            redis.opsForSet().add(RedisKeys.GENRES, song.getGenre());
        }
        if (song.getArtistId() != null) {
            redis.opsForSet().add(artistSongsKey(song.getArtistId()), String.valueOf(id));
        }
        if (song.getAlbumId() != null) {
            redis.opsForSet().add(albumSongsKey(song.getAlbumId()), String.valueOf(id));
        }

        // 标签索引（SVC-02 按标签检索）：先清掉旧标签里的这首歌，再写入当前标签
        List<String> tags = vo.getTags() == null ? List.of() : vo.getTags();
        Set<String> currentTags = new HashSet<>(tags);
        Set<String> knownTags = redis.opsForSet().members(RedisKeys.TAGS);
        if (knownTags != null) {
            for (String oldTag : knownTags) {
                if (!currentTags.contains(oldTag)) {
                    redis.opsForSet().remove(RedisKeys.tag(oldTag), String.valueOf(id));
                }
            }
        }
        for (String tag : tags) {
            redis.opsForSet().add(RedisKeys.tag(tag), String.valueOf(id));
            redis.opsForSet().add(RedisKeys.TAGS, tag);
        }

        log.info("[曲库索引] 已同步歌曲 id={} title={}", id, song.getTitle());
    }

    /** 下架 / 删除：清掉读模型里的所有痕迹 */
    public void removeSong(Long songId, String genre) {
        if (songId == null) {
            return;
        }
        String id = String.valueOf(songId);
        redis.delete(RedisKeys.song(songId));
        redis.delete(RedisKeys.lyric(songId));
        redis.opsForSet().remove(RedisKeys.SONG_IDS, id);
        redis.opsForZSet().remove(RedisKeys.RANK_PLAY, id);
        redis.opsForZSet().remove(RedisKeys.RANK_NEW, id);
        if (StringUtils.hasText(genre)) {
            redis.opsForSet().remove(RedisKeys.genre(genre), id);
        }
        // 歌手/专辑/标签的歌曲集合里也移除（扫描成本可接受：仅管理员下架时触发）
        redis.keys(RedisKeys.PREFIX + "music:artist:*:songs").forEach(key -> redis.opsForSet().remove(key, id));
        redis.keys(RedisKeys.PREFIX + "music:album:*:songs").forEach(key -> redis.opsForSet().remove(key, id));
        Set<String> knownTags = redis.opsForSet().members(RedisKeys.TAGS);
        if (knownTags != null) {
            for (String tag : knownTags) {
                redis.opsForSet().remove(RedisKeys.tag(tag), id);
            }
        }
        log.info("[曲库索引] 已移除歌曲 id={}", songId);
    }

    /** 歌词变更：同步或清空 */
    public void syncLyric(Long songId, String content) {
        if (songId == null) {
            return;
        }
        if (StringUtils.hasText(content)) {
            redis.opsForValue().set(RedisKeys.lyric(songId), content);
        } else {
            redis.delete(RedisKeys.lyric(songId));
        }
    }

    /** 歌手资料变更：同步到 Redis（歌手详情页直接读 Redis） */
    public void syncArtist(SingerInfo singer) {
        if (singer == null || singer.getId() == null) {
            return;
        }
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
        redis.opsForValue().set(RedisKeys.artist(singer.getId()), JsonUtils.toJson(vo));
        redis.opsForSet().add(RedisKeys.ARTIST_IDS, String.valueOf(singer.getId()));
        log.info("[曲库索引] 已同步歌手 id={} name={}", singer.getId(), singer.getName());
    }

    /**
     * 歌手被删除：清掉 Redis 里的歌手详情与索引，避免前台还能打开已删除歌手的页面。
     * <p>删除前 {@code CatalogAdminService.deleteSinger} 已经确保该歌手名下没有歌曲。</p>
     */
    public void removeArtist(Long singerId) {
        if (singerId == null) {
            return;
        }
        redis.delete(RedisKeys.artist(singerId));
        redis.opsForSet().remove(RedisKeys.ARTIST_IDS, String.valueOf(singerId));
        log.info("[曲库索引] 已移除歌手 id={}", singerId);
    }

    /** 专辑资料变更：同步到 Redis */
    public void syncAlbum(MusicAlbum album) {
        if (album == null || album.getId() == null) {
            return;
        }
        AlbumVO vo = new AlbumVO();
        vo.setId(album.getId());
        vo.setTitle(album.getName());
        vo.setArtistId(album.getArtistId());
        vo.setCoverUrl(album.getCoverUrl());
        vo.setReleaseDate(album.getReleaseDate() == null ? null : album.getReleaseDate().toString());
        vo.setDescription(album.getDescription());
        vo.setSongCount((int) countSongsInAlbum(album.getId()));
        redis.opsForValue().set(RedisKeys.album(album.getId()), JsonUtils.toJson(vo));
        redis.opsForSet().add(RedisKeys.ALBUM_IDS, String.valueOf(album.getId()));
        log.info("[曲库索引] 已同步专辑 id={} name={}", album.getId(), album.getName());
    }

    // ---------------------------------------------------------------- 内部

    private int countSongsInAlbum(Long albumId) {
        try {
            Long size = redis.opsForSet().size(albumSongsKey(albumId));
            return size == null ? 0 : size.intValue();
        } catch (Exception e) {
            return 0;
        }
    }

    public List<String> tagsOf(Long songId) {
        return songTagMapper.selectList(new LambdaQueryWrapper<MusicSongTag>()
                        .eq(MusicSongTag::getSongId, songId)
                        .orderByAsc(MusicSongTag::getId))
                .stream().map(MusicSongTag::getTagName).toList();
    }

    public String findLyric(Long songId) {
        MusicLyric lyric = lyricMapper.selectOne(new LambdaQueryWrapper<MusicLyric>()
                .eq(MusicLyric::getSongId, songId)
                .last("limit 1"));
        return lyric == null ? null : lyric.getContent();
    }

    private String artistSongsKey(Long artistId) {
        return RedisKeys.PREFIX + "music:artist:" + artistId + ":songs";
    }

    private String albumSongsKey(Long albumId) {
        return RedisKeys.PREFIX + "music:album:" + albumId + ":songs";
    }

    private long releaseScore(LocalDate releaseDate) {
        if (releaseDate == null) {
            return 0L;
        }
        return releaseDate.atStartOfDay(ZoneId.systemDefault()).toEpochSecond();
    }
}
