package com.fantasy.music.seed;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.music.entity.MusicAlbum;
import com.fantasy.music.entity.MusicCategory;
import com.fantasy.music.entity.MusicLyric;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.MusicSongTag;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.mapper.MusicAlbumMapper;
import com.fantasy.music.mapper.MusicCategoryMapper;
import com.fantasy.music.mapper.MusicLyricMapper;
import com.fantasy.music.mapper.MusicSongMapper;
import com.fantasy.music.mapper.MusicSongTagMapper;
import com.fantasy.music.mapper.SingerInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把种子曲库（{@code data/catalog.json}）导入 MySQL 的 music_* 表。
 *
 * <p>目的：让后台审核/发布功能一上线就能编辑现有 69 首演示歌曲，而不是从空表开始。
 * 只在 {@code music_song} 为空时执行；导入的歌曲直接置为「已通过 + 已发布」，
 * 与 Redis 里已有的读模型保持一致。</p>
 *
 * <p>导入失败只记日志、不影响服务启动（Redis 读模型仍然可用）。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogDbBootstrap implements ApplicationRunner {

    private final MusicSongMapper songMapper;
    private final MusicAlbumMapper albumMapper;
    private final MusicCategoryMapper categoryMapper;
    private final MusicLyricMapper lyricMapper;
    private final MusicSongTagMapper tagMapper;
    private final SingerInfoMapper singerMapper;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        Long existing = songMapper.selectCount(null);
        if (existing != null && existing > 0) {
            log.info("[曲库DB] music_song 已有 {} 条，跳过种子导入", existing);
            syncVipOnlyFromSeed();
            return;
        }
        try (InputStream in = new ClassPathResource("data/catalog.json").getInputStream()) {
            JsonNode root = objectMapper.readTree(in);
            Map<String, Long> categories = importCategories(root.path("songs"));
            importArtists(root.path("artists"));
            importAlbums(root.path("albums"));
            int songs = importSongs(root.path("songs"), categories);
            importLyrics(root.path("lyrics"));
            log.info("[曲库DB] 种子导入完成：歌手/专辑/歌曲分别 {} / {} / {} 条，分类 {} 个",
                    singerMapper.selectCount(null), albumMapper.selectCount(null), songs, categories.size());
        } catch (Exception e) {
            log.warn("[曲库DB] 种子导入失败（不影响 Redis 读模型）: {}", e.getMessage(), e);
        }
    }

    /**
     * 存量补丁：把 catalog.json 里 vipOnly=true 的歌曲回填到 music_song.vip_only。
     *
     * <p>幂等，只把 0 改成 1，不动后台已手工设置的值；每次启动跑一次，成本是解析一次种子 JSON。</p>
     */
    private void syncVipOnlyFromSeed() {
        try (InputStream in = new ClassPathResource("data/catalog.json").getInputStream()) {
            JsonNode root = objectMapper.readTree(in);
            List<Long> vipIds = new java.util.ArrayList<>();
            for (JsonNode node : root.path("songs")) {
                if (node.path("vipOnly").asBoolean(false)) {
                    vipIds.add(node.path("id").asLong());
                }
            }
            if (vipIds.isEmpty()) {
                return;
            }
            int updated = songMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<MusicSong>()
                    .in(MusicSong::getId, vipIds)
                    .eq(MusicSong::getVipOnly, false)
                    .set(MusicSong::getVipOnly, true));
            if (updated > 0) {
                log.info("[曲库DB] 已按种子回填 vip_only，更新 {} 首（共 {} 首 VIP 专属）", updated, vipIds.size());
            }
        } catch (Exception e) {
            log.warn("[曲库DB] vip_only 回填失败（不影响启动）: {}", e.getMessage());
        }
    }

    /** 曲风分类：把种子里的 genre 去重后建成一级分类，返回 genre -> categoryId */
    private Map<String, Long> importCategories(JsonNode songs) {
        Map<String, Long> genreToId = new LinkedHashMap<>();
        for (JsonNode node : songs) {
            String genre = text(node, "genre");
            if (!StringUtils.hasText(genre) || genreToId.containsKey(genre)) {
                continue;
            }
            MusicCategory exists = categoryMapper.selectOne(new LambdaQueryWrapper<MusicCategory>()
                    .eq(MusicCategory::getName, genre)
                    .isNull(MusicCategory::getParentId)
                    .last("limit 1"));
            if (exists == null) {
                MusicCategory category = new MusicCategory();
                category.setName(genre);
                category.setLevel(1);
                category.setSortNo(genreToId.size());
                category.setStatus("ENABLED");
                categoryMapper.insert(category);
                genreToId.put(genre, category.getId());
            } else {
                genreToId.put(genre, exists.getId());
            }
        }
        return genreToId;
    }

    private void importArtists(JsonNode artists) {
        for (JsonNode node : artists) {
            SingerInfo singer = new SingerInfo();
            singer.setId(longValue(node, "id"));
            singer.setName(text(node, "name"));
            singer.setAvatarUrl(text(node, "avatarUrl"));
            singer.setCoverUrl(text(node, "coverUrl"));
            singer.setBio(text(node, "bio"));
            singer.setGenre(text(node, "genre"));
            singer.setRegion(text(node, "region"));
            singer.setFollowerCount(longValue(node, "followerCount"));
            singer.setSongCount(intValue(node, "songCount"));
            singer.setAlbumCount(intValue(node, "albumCount"));
            singer.setPinyin(text(node, "pinyin"));
            singer.setInitials(text(node, "initials"));
            singer.setStatus("ENABLED");
            singerMapper.insert(singer);
        }
    }

    private void importAlbums(JsonNode albums) {
        for (JsonNode node : albums) {
            MusicAlbum album = new MusicAlbum();
            album.setId(longValue(node, "id"));
            album.setName(text(node, "title"));
            album.setArtistId(longValue(node, "artistId"));
            album.setCoverUrl(text(node, "coverUrl"));
            album.setReleaseDate(date(node, "releaseDate"));
            album.setDescription(text(node, "description"));
            album.setPublishStatus("PUBLISHED");
            albumMapper.insert(album);
        }
    }

    private int importSongs(JsonNode songs, Map<String, Long> genreToId) {
        int count = 0;
        for (JsonNode node : songs) {
            MusicSong song = new MusicSong();
            song.setId(longValue(node, "id"));
            song.setTitle(text(node, "title"));
            song.setSubtitle(text(node, "subtitle"));
            song.setArtistId(longValue(node, "artistId"));
            song.setArtistName(text(node, "artistName"));
            song.setAlbumId(longValue(node, "albumId"));
            song.setAlbumName(text(node, "albumName"));
            song.setCoverUrl(text(node, "coverUrl"));
            song.setAudioUrl(text(node, "audioUrl"));
            song.setDuration(intValue(node, "duration"));
            song.setReleaseDate(date(node, "releaseDate"));
            song.setPlayCount(longValue(node, "playCount"));
            song.setFavoriteCount(longValue(node, "favoriteCount"));
            song.setTrackNo(intValue(node, "trackNo"));
            song.setPinyin(text(node, "pinyin"));
            song.setInitials(text(node, "initials"));
            song.setHasLyric(node.path("hasLyric").asBoolean(true));
            song.setVipOnly(node.path("vipOnly").asBoolean(false));
            // 种子可显式指定 songLevel（2=超级会员）；只写 vipOnly 时按普通会员 1 处理
            Integer seedLevelNode = intValue(node, "songLevel");
            int seedLevel = seedLevelNode == null ? 0 : seedLevelNode;
            if (seedLevel <= 0 && song.getVipOnly()) {
                seedLevel = 1;
            }
            song.setSongLevel(seedLevel);

            String genre = text(node, "genre");
            song.setGenre(genre);
            if (StringUtils.hasText(genre)) {
                song.setCategoryId(genreToId.get(genre));
            }
            song.setReviewStatus("APPROVED");
            song.setPublishStatus("PUBLISHED");
            songMapper.insert(song);

            for (JsonNode tagNode : node.path("tags")) {
                if (!tagNode.isTextual() || !StringUtils.hasText(tagNode.asText())) {
                    continue;
                }
                MusicSongTag tag = new MusicSongTag();
                tag.setSongId(song.getId());
                tag.setTagName(tagNode.asText().trim());
                tagMapper.insert(tag);
            }
            count++;
        }
        return count;
    }

    private void importLyrics(JsonNode lyrics) {
        Iterator<Map.Entry<String, JsonNode>> it = lyrics.fields();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> entry = it.next();
            try {
                MusicLyric lyric = new MusicLyric();
                lyric.setSongId(Long.valueOf(entry.getKey()));
                lyric.setContent(entry.getValue().asText());
                lyricMapper.insert(lyric);
            } catch (NumberFormatException e) {
                log.debug("[曲库DB] 歌词 key 不是歌曲ID：{}", entry.getKey());
            }
        }
    }

    // ---------------------------------------------------------------- JSON 取值

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private Long longValue(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asLong();
    }

    private Integer intValue(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asInt();
    }

    private LocalDate date(JsonNode node, String field) {
        String value = text(node, field);
        return StringUtils.hasText(value) ? LocalDate.parse(value) : null;
    }
}
