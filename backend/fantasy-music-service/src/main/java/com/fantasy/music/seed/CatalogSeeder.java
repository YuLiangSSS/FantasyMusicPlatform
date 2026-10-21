package com.fantasy.music.seed;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fantasy.common.model.AlbumVO;
import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.util.JsonUtils;
import com.fantasy.music.repository.MusicRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 曲库种子数据导入器：
 * <p>首次启动时把 classpath:data/catalog.json 中的音乐信息写入 Redis，
 * 之后所有查询都直接走 Redis，不再依赖数据库。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogSeeder implements ApplicationRunner {

    private final MusicRepository repository;

    @Value("${fantasy.music.seed-enabled:true}")
    private boolean seedEnabled;

    @Value("${fantasy.music.force-reseed:false}")
    private boolean forceReseed;

    @Override
    public void run(ApplicationArguments args) {
        if (!seedEnabled) {
            log.info("[曲库] 已关闭种子导入");
            return;
        }
        if (!forceReseed && repository.isSeeded()) {
            log.info("[曲库] Redis 中已存在曲库数据，跳过导入（歌曲 {} 首）", repository.allSongs().size());
            return;
        }
        try {
            loadAndSave();
        } catch (Exception e) {
            log.error("[曲库] 种子数据导入失败", e);
        }
    }

    private void loadAndSave() throws Exception {
        ClassPathResource resource = new ClassPathResource("data/catalog.json");
        if (!resource.exists()) {
            log.warn("[曲库] 未找到 data/catalog.json，跳过导入");
            return;
        }
        JsonNode root;
        try (InputStream in = resource.getInputStream()) {
            root = JsonUtils.mapper().readTree(in);
        }

        List<ArtistVO> artists = JsonUtils.mapper().convertValue(root.get("artists"),
                JsonUtils.mapper().getTypeFactory().constructCollectionType(List.class, ArtistVO.class));
        List<AlbumVO> albums = JsonUtils.mapper().convertValue(root.get("albums"),
                JsonUtils.mapper().getTypeFactory().constructCollectionType(List.class, AlbumVO.class));

        List<SongVO> songs = new ArrayList<>();
        for (JsonNode node : root.get("songs")) {
            ObjectNode copy = ((ObjectNode) node).deepCopy();
            copy.remove("lyric");
            songs.add(JsonUtils.mapper().convertValue(copy, SongVO.class));
        }

        Map<Long, String> lyrics = new HashMap<>();
        JsonNode lyricsNode = root.get("lyrics");
        if (lyricsNode != null) {
            Iterator<Map.Entry<String, JsonNode>> it = lyricsNode.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> entry = it.next();
                lyrics.put(Long.valueOf(entry.getKey()), entry.getValue().asText());
            }
        }

        List<Long> banners = new ArrayList<>();
        if (root.has("banners")) {
            root.get("banners").forEach(n -> banners.add(n.asLong()));
        }
        List<String> hotKeywords = new ArrayList<>();
        if (root.has("hotKeywords")) {
            root.get("hotKeywords").forEach(n -> hotKeywords.add(n.asText()));
        }

        repository.clearAll();
        repository.saveCatalog(artists, albums, songs, lyrics, banners, hotKeywords);
    }
}
