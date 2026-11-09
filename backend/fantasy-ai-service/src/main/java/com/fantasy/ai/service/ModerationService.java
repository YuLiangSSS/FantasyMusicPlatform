package com.fantasy.ai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.ai.client.ArkClient;
import com.fantasy.ai.config.AiProperties;
import com.fantasy.ai.dto.ModerationResult;
import com.fantasy.common.constant.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内容安全语义复核（第二道防线）。
 *
 * <p>敏感词库能拦掉明显脏词，这里用大模型补「变体、谐音、阴阳怪气、导流」这类规则库抓不到的。
 * 策略：结果缓存 + 每日配额 + 超时降级，任何异常都返回 SKIPPED 让业务放行。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModerationService {

    private static final String SYSTEM_PROMPT = """
            你是中文内容安全审核员。判断用户输入是否违规，类别包括：色情低俗、暴力血腥、政治敏感、辱骂攻击、违法交易、个人隐私、广告导流。
            注意识别谐音、拼音缩写、符号插入、拆字等变体表达。
            只输出 JSON，不要解释：
            {"level":"SAFE|SUSPECT|VIOLATION","categories":["类别"],"reason":"不超过30字"}
            SAFE=正常；SUSPECT=擦边/需人工复核；VIOLATION=明确违规。
            """;

    private final ArkClient arkClient;
    private final AiProperties properties;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    /** 供业务方调用：判定一段文本 */
    public ModerationResult moderate(Long userId, String scene, String text) {
        AiProperties.Moderation cfg = properties.getModeration();
        long start = System.currentTimeMillis();
        if (!properties.isEnabled() || !cfg.isEnabled()) {
            return ModerationResult.skipped("AI 复核未启用", start);
        }
        String content = text == null ? "" : text.trim();
        if (content.length() < 2) {
            return new ModerationResult("SAFE", List.of(), "文本过短", model(), 0, true, System.currentTimeMillis() - start);
        }
        if (content.length() > cfg.getMaxInputChars()) {
            content = content.substring(0, cfg.getMaxInputChars());
        }

        String cacheKey = RedisKeys.PREFIX + "ai:moderation:" + sha256(scene + "|" + content);
        ModerationResult cached = readCache(cacheKey);
        if (cached != null) {
            return cached.withLatency(System.currentTimeMillis() - start);
        }

        if (!arkClient.isConfigured()) {
            return ModerationResult.skipped("AI 未配置密钥", start);
        }
        if (!tryConsumeQuota(userId, cfg.getDailyQuota())) {
            return ModerationResult.skipped("今日 AI 复核次数已用完", start);
        }

        try {
            ArkClient.ChatResult chat = arkClient.chat(SYSTEM_PROMPT, content);
            ModerationResult result = parse(chat, System.currentTimeMillis() - start);
            writeCache(cacheKey, result, cfg.getCacheTtlSeconds());
            if (!"SAFE".equals(result.getLevel())) {
                log.info("[AI复核] user={} scene={} level={} reason={} 文本={}",
                        userId, scene, result.getLevel(), result.getReason(), abbreviate(content));
            }
            return result;
        } catch (Exception e) {
            log.warn("[AI复核] 调用失败，放行：{}", e.getMessage());
            return ModerationResult.skipped("AI 暂不可用：" + e.getMessage(), start);
        }
    }

    private ModerationResult parse(ArkClient.ChatResult chat, long latency) {
        String raw = chat.content() == null ? "" : chat.content().trim();
        if (raw.startsWith("```")) {
            raw = raw.replaceAll("^```[a-zA-Z]*", "").replaceAll("```$", "").trim();
        }
        String level = "SUSPECT";
        List<String> categories = new ArrayList<>();
        String reason = "";
        try {
            JsonNode node = objectMapper.readTree(raw);
            String parsed = node.path("level").asText("SUSPECT").toUpperCase();
            if (List.of("SAFE", "SUSPECT", "VIOLATION").contains(parsed)) {
                level = parsed;
            }
            node.path("categories").forEach(item -> {
                if (StringUtils.hasText(item.asText())) {
                    categories.add(item.asText());
                }
            });
            reason = node.path("reason").asText("");
        } catch (Exception e) {
            log.warn("[AI复核] 返回不是合法 JSON，按 SUSPECT 处理：{}", abbreviate(raw));
        }
        return new ModerationResult(level, categories, reason, model(), chat.latencyMs(), false, latency);
    }

    private boolean tryConsumeQuota(Long userId, int dailyQuota) {
        if (userId == null || dailyQuota <= 0) {
            return true;
        }
        try {
            String key = RedisKeys.PREFIX + "ai:quota:" + userId + ":" + LocalDate.now();
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, Duration.ofDays(2));
            }
            return count == null || count <= dailyQuota;
        } catch (Exception e) {
            log.warn("[AI复核] 配额校验失败，放行：{}", e.getMessage());
            return true;
        }
    }

    private ModerationResult readCache(String key) {
        try {
            String json = redis.opsForValue().get(key);
            if (!StringUtils.hasText(json)) {
                return null;
            }
            JsonNode node = objectMapper.readTree(json);
            List<String> categories = new ArrayList<>();
            node.path("categories").forEach(item -> categories.add(item.asText()));
            return new ModerationResult(
                    node.path("level").asText("SAFE"),
                    categories,
                    node.path("reason").asText(""),
                    node.path("model").asText(model()),
                    0, true, 0L);
        } catch (Exception e) {
            return null;
        }
    }

    private void writeCache(String key, ModerationResult result, long ttlSeconds) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("level", result.getLevel());
            payload.put("categories", result.getCategories());
            payload.put("reason", result.getReason());
            payload.put("model", result.getModel());
            redis.opsForValue().set(key, objectMapper.writeValueAsString(payload), Duration.ofSeconds(ttlSeconds));
        } catch (Exception e) {
            log.debug("[AI复核] 写缓存失败：{}", e.getMessage());
        }
    }

    private String model() {
        return properties.getModel();
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private String abbreviate(String text) {
        return text.length() <= 40 ? text : text.substring(0, 40) + "…";
    }
}
