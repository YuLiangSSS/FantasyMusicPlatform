package com.fantasy.music.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 调用 ai-service 的内部审核接口：歌手提交审核时复核音频（含语音转写）与歌词。
 *
 * <p>AI 服务不可用、未配置模型或超时一律返回 null（放行），不能因为 AI 挂了导致发歌失败。</p>
 */
@Slf4j
@Component
public class AiAuditClient {

    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    @Value("${fantasy.ai.service-url:http://127.0.0.1:8084}")
    private String serviceUrl;

    @Value("${fantasy.internal.key:}")
    private String internalKey;

    public AiAuditClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * @return 审核结果；AI 不可用/未配置/异常时返回 null（按放行处理）
     */
    public Audit audit(String audioUrl, String title, String lyric) {
        if (!StringUtils.hasText(internalKey)) {
            return null;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("audioUrl", audioUrl);
        body.put("title", title);
        body.put("lyric", lyric);
        try {
            String json = restClient.post()
                    .uri(serviceUrl.replaceAll("/+$", "") + "/api/ai/internal/moderate/audio")
                    .header("X-Internal-Key", internalKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            JsonNode root = objectMapper.readTree(json == null ? "{}" : json);
            if (root.path("code").asInt(0) != 200) {
                log.warn("[AI 提交审核] ai-service 返回异常：{}", root.path("message").asText(""));
                return null;
            }
            JsonNode data = root.path("data");
            String level = data.path("level").asText("SKIPPED");
            String reason = data.path("reason").asText("");
            StringBuilder categories = new StringBuilder();
            data.path("categories").forEach(item -> {
                if (categories.length() > 0) {
                    categories.append(',');
                }
                categories.append(item.asText(""));
            });
            log.info("[AI 提交审核] title={} level={} reason={}", title, level, reason);
            return new Audit(level, reason, categories.toString(),
                    data.path("hitWord").asText(""),
                    data.path("transcript").asText(""),
                    data.path("source").asText(""),
                    data.path("model").asText(""),
                    data.path("latencyMs").asInt(0));
        } catch (Exception e) {
            log.warn("[AI 提交审核] 调用失败（按放行处理）：{}", e.getMessage());
            return null;
        }
    }

    /** 审核结果 */
    public record Audit(String level, String reason, String categories, String hitWord,
                        String transcript, String source, String model, int latencyMs) {
        public boolean violation() {
            return "VIOLATION".equalsIgnoreCase(level);
        }
    }
}
