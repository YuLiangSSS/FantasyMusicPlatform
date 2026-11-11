package com.fantasy.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 原版歌词检索：按「歌名 + 歌手」去 QQ 音乐公开接口查 LRC，命中就直接用原唱歌词。
 *
 * <p>背景：{@code LyricService} 的大模型 prompt 明确要求「原创、不要照抄已有歌曲」，
 * 所以 AI 写出来的词必然和原唱不同。用户在「发布新歌」里上传的往往是已有歌曲，
 * 期望的是这首歌本身的歌词，因此先走检索、查不到再由 AI 创作。</p>
 *
 * <p>稳定性：接口是公开但非官方的，超时 3/5 秒，任何异常都返回 empty 由上层降级，
 * 不会让歌词功能整体失败。</p>
 */
@Slf4j
@Component
public class OriginalLyricFinder {

    private static final String SEARCH_URL =
            "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?w={kw}&format=json&n=10&p=1";
    private static final String LYRIC_URL =
            "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid={mid}&format=json&nobase64=0";

    /** 歌名里的补充说明：不遗憾 (《你的婚礼》电影主题曲) → 不遗憾 */
    private static final Pattern BRACKET = Pattern.compile("[（(【\\[].*?[)）】\\]]");
    private static final Pattern IGNORED_CHARS =
            Pattern.compile("[\\s·・.。,，!！?？'\"“”‘’\\-—_/+&]");
    /** 抓取来源的标记行，留着会显示在播放器里 */
    private static final Pattern DROP_TAG =
            Pattern.compile("^\\[(by|offset|kana|re|ve|length):.*]$", Pattern.CASE_INSENSITIVE);
    /** 制作人员行的关键词：命中且带冒号就视为署名，不是歌词 */
    private static final String[] CREDIT_WORDS = {
            "作词", "作曲", "编曲", "制作人", "音乐制作", "制作", "监制", "吉他", "贝斯",
            "鼓", "弦乐", "和音", "录音", "混音", "母带", "统筹", "版权", "经纪",
            "企宣", "助理", "妆发", "词", "曲", "OP", "SP"
    };
    private static final Pattern TIME_TAG = Pattern.compile("\\[\\d{1,2}:\\d{1,2}(?:[.:]\\d{1,3})?]");

    private final ObjectMapper objectMapper;
    private final RestClient client;

    public OriginalLyricFinder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder()
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.REFERER, "https://y.qq.com/")
                .defaultHeader(HttpHeaders.USER_AGENT,
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                                + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                .build();
    }

    /**
     * 查原版歌词。
     *
     * @param title           歌名
     * @param artist          歌手，可为空（为空时只按歌名匹配，取排在最前的同名曲目）
     * @param durationSeconds 本地音频时长，用于在同名曲目里挑版本，可为空
     */
    public Optional<String> find(String title, String artist, Integer durationSeconds) {
        if (!StringUtils.hasText(title)) {
            return Optional.empty();
        }
        JsonNode best = pickBest(search(title, artist), title, artist, durationSeconds);
        if (best == null) {
            return Optional.empty();
        }
        String songMid = best.path("songmid").asText("");
        if (!StringUtils.hasText(songMid)) {
            return Optional.empty();
        }
        String lrc = fetchLyric(songMid, title, artist);
        if (!StringUtils.hasText(lrc)) {
            return Optional.empty();
        }
        log.info("[原版歌词] 命中《{}》- {}（songmid={}，{} 行）",
                best.path("songname").asText(""), best.path("singer").path(0).path("name").asText(""),
                songMid, lrc.split("\n").length);
        return Optional.of(lrc);
    }

    private JsonNode search(String title, String artist) {
        String keyword = StringUtils.hasText(artist) ? title.trim() + " " + artist.trim() : title.trim();
        try {
            String body = client.get().uri(SEARCH_URL, keyword).retrieve().body(String.class);
            return objectMapper.readTree(body).path("data").path("song").path("list");
        } catch (Exception e) {
            log.warn("[原版歌词] 搜索失败（{}）：{}", keyword, e.getMessage());
            return null;
        }
    }

    /** 同名曲目可能有翻唱、live、翻录，按「歌手匹配 + 时长接近」打分选最像原唱的一条 */
    private JsonNode pickBest(JsonNode list, String title, String artist, Integer durationSeconds) {
        if (list == null || !list.isArray() || list.isEmpty()) {
            return null;
        }
        String target = normalize(title);
        JsonNode best = null;
        int bestScore = -1;
        for (JsonNode node : list) {
            if (!normalize(node.path("songname").asText("")).equals(target)) {
                continue;
            }
            int score = 0;
            if (StringUtils.hasText(artist) && singerMatches(node, artist)) {
                score += 4;
            }
            int interval = node.path("interval").asInt(0);
            if (durationSeconds != null && durationSeconds > 30 && interval > 0
                    && Math.abs(interval - durationSeconds) <= 15) {
                score += 2;
            }
            if (score > bestScore) {
                bestScore = score;
                best = node;
            }
        }
        return best;
    }

    private boolean singerMatches(JsonNode song, String artist) {
        String target = artist.trim();
        for (JsonNode singer : song.path("singer")) {
            String name = singer.path("name").asText("");
            if (StringUtils.hasText(name) && (name.contains(target) || target.contains(name))) {
                return true;
            }
        }
        return false;
    }

    private String fetchLyric(String songMid, String title, String artist) {
        try {
            String body = client.get().uri(LYRIC_URL, songMid).retrieve().body(String.class);
            String encoded = objectMapper.readTree(body).path("lyric").asText("");
            if (!StringUtils.hasText(encoded)) {
                return "";
            }
            String raw = new String(Base64.getMimeDecoder().decode(encoded), StandardCharsets.UTF_8);
            return clean(raw, title, artist);
        } catch (Exception e) {
            log.warn("[原版歌词] 取词失败（songmid={}）：{}", songMid, e.getMessage());
            return "";
        }
    }

    /** 只保留带时间轴的歌词行，去掉抓取标记、制作人员署名与开头的曲目标题行；行数太少视为无效，交给 AI 兜底 */
    private String clean(String raw, String title, String artist) {
        StringBuilder sb = new StringBuilder();
        sb.append("[ti:").append(title.trim()).append("]\n");
        sb.append("[ar:").append(StringUtils.hasText(artist) ? artist.trim() : "佚名").append("]\n");
        int lines = 0;
        for (String line : raw.replace("\r\n", "\n").replace('\r', '\n').split("\n")) {
            String text = line.trim();
            if (text.isEmpty() || DROP_TAG.matcher(text).matches() || !TIME_TAG.matcher(text).find()) {
                continue;
            }
            String content = TIME_TAG.matcher(text).replaceAll("").trim();
            if (isCredit(content) || isTitleLine(content, title)) {
                continue;
            }
            sb.append(text).append('\n');
            lines++;
        }
        return lines >= 8 ? sb.toString().trim() : "";
    }

    /** 形如「弦乐编写：李荣浩」「OP：北京梦织音传媒」的署名行 */
    private boolean isCredit(String content) {
        if (!content.contains(":") && !content.contains("：")) {
            return false;
        }
        for (String word : CREDIT_WORDS) {
            if (content.contains(word)) {
                return true;
            }
        }
        return false;
    }

    /** 形如「不遗憾 (《你的婚礼》电影主题曲) - 李荣浩」的曲目标题行 */
    private boolean isTitleLine(String content, String title) {
        return StringUtils.hasText(title) && content.contains(title.trim())
                && (content.contains(" - ") || content.contains("《"));
    }

    /** 去掉括号补充说明和标点空格，便于「不遗憾」与「不遗憾 (《你的婚礼》电影主题曲)」判等 */
    private String normalize(String text) {
        if (text == null) {
            return "";
        }
        String stripped = BRACKET.matcher(text).replaceAll("");
        return IGNORED_CHARS.matcher(stripped).replaceAll("").toLowerCase();
    }
}
