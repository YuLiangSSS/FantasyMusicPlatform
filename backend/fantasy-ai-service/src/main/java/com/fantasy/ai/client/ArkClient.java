package com.fantasy.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容的对话模型客户端（火山方舟 / DeepSeek 通用）。
 *
 * <p>只做一件事：给 system + user 两条消息，拿回一段文本和 token 用量。
 * 密钥解析顺序：配置项 → 环境变量 → 本地文件（.tools/ai-key.txt）。</p>
 */
@Slf4j
@Component
public class ArkClient {

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;
    private volatile String resolvedKey;

    public ArkClient(AiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(Math.max(5, properties.getTimeoutSeconds())));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * 启动时预热：先用 /models 建立 TLS 连接。
     *
     * <p>实测首次调用要 5 秒以上做握手，如果不预热，用户发的第一条评论会白等；
     * 预热放在独立线程，失败也不影响启动。</p>
     */
    @jakarta.annotation.PostConstruct
    void warmUp() {
        if (!StringUtils.hasText(apiKey())) {
            return;
        }
        Thread thread = new Thread(() -> {
            long start = System.currentTimeMillis();
            try {
                restClient.get()
                        .uri(properties.getBaseUrl() + "/models")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey())
                        .retrieve()
                        .body(String.class);
                log.info("[AI] 连接预热完成，耗时 {}ms", System.currentTimeMillis() - start);
            } catch (Exception e) {
                log.warn("[AI] 连接预热失败（不影响使用）：{}", e.getMessage());
            }
        }, "ai-warmup");
        thread.setDaemon(true);
        thread.start();
    }

    /** 是否已配置可用密钥 */
    public boolean isConfigured() {
        return StringUtils.hasText(apiKey());
    }

    /** 调用对话补全；失败抛异常由上层决定降级策略 */
    public ChatResult chat(String systemPrompt, String userPrompt) {
        return chat(systemPrompt, userPrompt, properties.getMaxTokens(), properties.getTemperature());
    }

    /** 可分别指定 token 上限与温度的对话补全（生成歌词比内容审核长，token/温度更高） */
    public ChatResult chat(String systemPrompt, String userPrompt, int maxTokens, double temperature) {
        String key = apiKey();
        if (!StringUtils.hasText(key)) {
            throw new IllegalStateException("AI 密钥未配置");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", properties.getModel());
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", systemPrompt));
        messages.add(Map.of("role", "user", "content", userPrompt));
        payload.put("messages", messages);
        payload.put("temperature", temperature);
        payload.put("max_tokens", maxTokens);
        payload.put("response_format", Map.of("type", "json_object"));        // 「深度思考」是火山方舟 Seed 系列参数；DeepSeek 等其它 OpenAI 兼容服务不认识，按域名判断后再下发
        if (properties.getBaseUrl() != null && properties.getBaseUrl().contains("volces")) {
            payload.put("thinking", Map.of("type", properties.isThinkingEnabled() ? "enabled" : "disabled"));
        }

        long start = System.currentTimeMillis();
        String body = restClient.post()
                .uri(properties.getBaseUrl() + "/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + key)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(String.class);
        long latency = System.currentTimeMillis() - start;

        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                throw new IllegalStateException("模型返回为空");
            }
            String content = choices.get(0).path("message").path("content").asText("");
            int promptTokens = root.path("usage").path("prompt_tokens").asInt(0);
            int completionTokens = root.path("usage").path("completion_tokens").asInt(0);
            return new ChatResult(content, promptTokens, completionTokens, latency);
        } catch (IOException e) {
            throw new IllegalStateException("模型返回解析失败：" + e.getMessage(), e);
        }
    }

    private String apiKey() {
        if (StringUtils.hasText(resolvedKey)) {
            return resolvedKey;
        }
        synchronized (this) {
            if (StringUtils.hasText(resolvedKey)) {
                return resolvedKey;
            }
            String key = properties.getApiKey();
            if (!StringUtils.hasText(key)) {
                key = System.getenv("ARK_API_KEY");
            }
            if (!StringUtils.hasText(key)) {
                key = System.getenv("DEEPSEEK_API_KEY");
            }
            if (!StringUtils.hasText(key)) {
                key = readKeyFile();
            }
            resolvedKey = key == null ? "" : key.trim();
            if (StringUtils.hasText(resolvedKey)) {
                log.info("[AI] 密钥已就绪（来源：{}，长度 {}）",
                        StringUtils.hasText(properties.getApiKey()) ? "配置" : "环境变量/本地文件", resolvedKey.length());
            } else {
                log.warn("[AI] 未找到密钥：配置 fantasy.ai.api-key、环境变量 ARK_API_KEY 或 {} 均可", properties.getKeyFile());
            }
            return resolvedKey;
        }
    }

    /** 从启动目录向上找 key 文件（jar 一般在 backend 下启动，项目根在上一级） */
    private String readKeyFile() {
        String file = properties.getKeyFile();
        if (!StringUtils.hasText(file)) {
            return null;
        }
        Path base = Path.of("").toAbsolutePath();
        for (int i = 0; i < 4 && base != null; i++) {
            Path candidate = base.resolve(file);
            if (Files.isReadable(candidate)) {
                try {
                    String content = Files.readString(candidate, StandardCharsets.UTF_8).trim();
                    if (StringUtils.hasText(content)) {
                        log.info("[AI] 从 {} 读取到密钥", candidate);
                        return content;
                    }
                } catch (IOException e) {
                    log.warn("[AI] 读取密钥文件失败 {}：{}", candidate, e.getMessage());
                }
            }
            base = base.getParent();
        }
        return null;
    }

    /** 一次对话结果 */
    public record ChatResult(String content, int promptTokens, int completionTokens, long latencyMs) {
    }
}
