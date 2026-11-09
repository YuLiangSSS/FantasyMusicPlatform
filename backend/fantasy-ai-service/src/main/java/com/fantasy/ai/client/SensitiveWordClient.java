package com.fantasy.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.ai.config.AiProperties;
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
 * 敏感词库客户端：调用 library-service 的内部接口，复用全站同一份违规词库。
 *
 * <p>即使大模型没配置，音频审核也能先用「常见违规词」过一遍。</p>
 */
@Slf4j
@Component
public class SensitiveWordClient {

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    @Value("${fantasy.internal.key:}")
    private String internalKey;

    public SensitiveWordClient(AiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * @return 命中的敏感词；未命中或调用失败返回 null
     */
    public String check(Long userId, String scene, String text) {
        if (!StringUtils.hasText(text) || !StringUtils.hasText(internalKey)) {
            return null;
        }
        String base = properties.getLibraryBaseUrl().replaceAll("/+$", "");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("userId", userId);
        body.put("scene", scene);
        body.put("text", text);
        try {
            String json = restClient.post()
                    .uri(base + "/api/library/sensitive/internal/check")
                    .header("X-Internal-Key", internalKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            JsonNode root = objectMapper.readTree(json == null ? "{}" : json);
            if (root.path("code").asInt(0) != 200) {
                log.warn("[AI-敏感词] 词库调用失败：{}", root.path("message").asText(""));
                return null;
            }
            JsonNode data = root.path("data");
            if (data.path("pass").asBoolean(true)) {
                return null;
            }
            String hit = data.path("hitWord").asText("");
            return StringUtils.hasText(hit) ? hit : "";
        } catch (Exception e) {
            log.warn("[AI-敏感词] 调用异常（跳过词库检查）：{}", e.getMessage());
            return null;
        }
    }
}
