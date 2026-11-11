package com.fantasy.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.ai.client.ArkClient;
import com.fantasy.ai.config.AiProperties;
import com.fantasy.ai.dto.LyricsRequest;
import com.fantasy.ai.dto.LyricsResult;
import com.fantasy.common.constant.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 歌词生成：优先调用大模型；未配置模型时用模板兜底，保证演示环境也能填出歌词。
 *
 * <p>输出统一为 LRC（带 [mm:ss.xx] 时间轴），前台播放器可直接显示滚动歌词。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LyricService {

    private static final String SYSTEM_PROMPT = """
            你是华语流行歌曲作词人。根据用户给的歌名、曲风、情绪，创作一首原创中文歌词。
            要求：
            1. 只输出 JSON：{"lyrics":"<LRC 文本>"}，不要解释；
            2. LRC 第一行写 [ti:歌名]，第二行写 [ar:歌手名]（未知就写 [ar:佚名]）；
            3. 之后每行格式 [mm:ss.xx]歌词，时间从 00:08 起、每条间隔 6~10 秒，16~24 行；
            4. 结构包含主歌、副歌、桥段，有画面感和记忆点，不出现脏话、政治、暴力等违规内容；
            5. 不要照抄已有歌曲的歌词。
            """;

    private static final String[] VERSE = {
            "风把夜色吹成一条河",
            "我在人海里认出你的轮廓",
            "路灯把影子拉得很长",
            "像没说完的那句晚安",
            "窗外的雨落得很慢",
            "慢到能听见心跳的回声",
            "我把心事折成纸船",
            "放它顺流去找你的方向",
            "旧照片翻到那一页",
            "时间在指尖轻轻发亮",
            "如果远方也有星光",
            "能不能替我照一照从前",
    };

    private static final String[] CHORUS = {
            "就让风替我说",
            "说我还记得",
            "记得那年的夏天",
            "和没兑现的承诺",
            "就让夜替我唱",
            "唱到天亮以前",
            "把所有的想念",
            "都唱成星光落在你身边",
    };

    private static final String[] BRIDGE = {
            "也许有一天我们会再遇见",
            "在某个没有告别的傍晚",
    };

    private final ArkClient arkClient;
    private final OriginalLyricFinder originalLyricFinder;
    private final AiProperties properties;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public LyricsResult generate(Long userId, LyricsRequest request) {
        long start = System.currentTimeMillis();
        String title = StringUtils.hasText(request.getTitle()) ? request.getTitle().trim() : "未命名";
        String artist = StringUtils.hasText(request.getArtist()) ? request.getArtist().trim() : "";
        String genre = StringUtils.hasText(request.getGenre()) ? request.getGenre().trim() : "华语流行";
        String mood = StringUtils.hasText(request.getMood()) ? request.getMood().trim() : "夜色与想念";

        LyricsResult result = new LyricsResult();

        // 1) 原版歌词优先：创作者上传的通常是已有歌曲，能查到原唱的词就不该让模型另写一版
        if (properties.getLyrics().isMatchOriginal()) {
            try {
                var original = originalLyricFinder.find(title, artist, request.getDuration());
                if (original.isPresent()) {
                    result.setLyrics(original.get());
                    result.setModel("qqmusic");
                    result.setSource("original");
                    result.setFallback(false);
                    result.setLatencyMs(System.currentTimeMillis() - start);
                    log.info("[AI-歌词] 命中原版 user={} title={} artist={} {} 字",
                            userId, title, artist, result.getLyrics().length());
                    return result;
                }
            } catch (Exception e) {
                log.warn("[AI-歌词] 原版检索异常，转 AI 创作：{}", e.getMessage());
            }
        }

        // 2) 大模型原创
        if (arkClient.isConfigured() && tryConsumeQuota(userId)) {
            try {
                String userPrompt = "歌名：" + title + "\n曲风：" + genre
                        + "\n情绪：" + mood + "\n时长（秒）：" + safeDuration(request.getDuration());
                ArkClient.ChatResult chat = arkClient.chat(SYSTEM_PROMPT, userPrompt,
                        properties.getLyrics().getMaxTokens(), properties.getLyrics().getTemperature());
                String lyrics = extractLyrics(chat.content());
                if (StringUtils.hasText(lyrics)) {
                    result.setLyrics(normalizeLrc(lyrics, title));
                    result.setModel(properties.getModel());
                    result.setSource("ai");
                    result.setFallback(false);
                    result.setLatencyMs(System.currentTimeMillis() - start);
                    log.info("[AI-歌词] user={} title={} 生成成功 {} 字", userId, title, result.getLyrics().length());
                    return result;
                }
            } catch (Exception e) {
                log.warn("[AI-歌词] 模型调用失败，改用模板：{}", e.getMessage());
            }
        }

        // 3) 模板兜底
        result.setLyrics(template(title, genre, mood));
        result.setModel("template");
        result.setSource("template");
        result.setFallback(true);
        result.setLatencyMs(System.currentTimeMillis() - start);
        log.info("[AI-歌词] user={} title={} 使用模板兜底", userId, title);
        return result;
    }

    private String extractLyrics(String content) {
        if (!StringUtils.hasText(content)) {
            return "";
        }
        String raw = content.trim();
        if (raw.startsWith("```")) {
            raw = raw.replaceAll("^```[a-zA-Z]*", "").replaceAll("```$", "").trim();
        }
        try {
            JsonNode node = objectMapper.readTree(raw);
            String lyrics = node.path("lyrics").asText("");
            if (StringUtils.hasText(lyrics)) {
                return lyrics.trim();
            }
        } catch (Exception ignored) {
            // 不是 JSON 时，直接当歌词文本处理
        }
        return raw;
    }

    /** 没有时间轴的就按 8 秒一行补上 LRC 时间轴 */
    private String normalizeLrc(String lyrics, String title) {
        String text = lyrics.replace("\r\n", "\n").trim();
        if (text.contains("[") && text.matches("(?s).*\\[\\d{1,2}:\\d{1,2}(?:[.:]\\d{1,3})?].*")) {
            return text;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("[ti:").append(title).append("]\n");
        sb.append("[ar:未知]\n");
        int index = 0;
        for (String line : text.split("\n")) {
            String clean = line.replaceAll("^\\[[^]]*]", "").trim();
            if (clean.isEmpty()) {
                continue;
            }
            int seconds = 8 * (index + 1);
            sb.append(String.format("[%02d:%02d.00]%s%n", seconds / 60, seconds % 60, clean));
            index += 1;
        }
        return sb.toString().trim();
    }

    /** 模板兜底：按歌名 hash 轮换句子，保证每次同一首歌稳定、不同歌不雷同 */
    private String template(String title, String genre, String mood) {
        int seed = Math.abs((title + genre + mood).hashCode());
        List<String> verse = pick(VERSE, 6, seed);
        List<String> chorus = pick(CHORUS, 8, seed + 3);
        List<String> bridge = pick(BRIDGE, 2, seed + 7);

        List<String> lines = new ArrayList<>();
        lines.add("[ti:" + title + "]");
        lines.add("[ar:佚名]");
        int index = 1;
        for (String line : verse.subList(0, 3)) {
            lines.add(lrc(index++, line));
        }
        for (String line : chorus.subList(0, 4)) {
            lines.add(lrc(index++, line));
        }
        for (String line : verse.subList(3, 6)) {
            lines.add(lrc(index++, line));
        }
        for (String line : chorus.subList(4, 8)) {
            lines.add(lrc(index++, line));
        }
        for (String line : bridge) {
            lines.add(lrc(index++, line));
        }
        lines.add(lrc(index, "—— " + mood + "，都藏在这首歌里 ——"));
        return String.join("\n", lines);
    }

    private static List<String> pick(String[] bank, int count, int seed) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add(bank[Math.floorMod(seed + i * 5, bank.length)]);
        }
        return out;
    }

    private static String lrc(int index, String text) {
        int seconds = 8 * index;
        return String.format(Locale.ROOT, "[%02d:%02d.00]%s", seconds / 60, seconds % 60, text);
    }

    private static int safeDuration(Integer duration) {
        if (duration == null || duration < 30) {
            return 180;
        }
        return Math.min(duration, 600);
    }

    private boolean tryConsumeQuota(Long userId) {
        int quota = properties.getLyrics().getDailyQuota();
        if (userId == null || quota <= 0) {
            return true;
        }
        try {
            String key = RedisKeys.PREFIX + "ai:lyrics:quota:" + userId + ":" + LocalDate.now();
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, Duration.ofDays(2));
            }
            return count == null || count <= quota;
        } catch (Exception e) {
            return true;
        }
    }
}
