package com.fantasy.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * 语音识别客户端（OpenAI Whisper 兼容的 /audio/transcriptions 接口）。
 *
 * <p>用于「音频审核」：把歌手上传的音频转成文字，再交给敏感词库与内容审核模型。
 * 未配置时整个步骤跳过，只审核标题/歌词文本。</p>
 */
@Slf4j
@Component
public class SpeechClient {

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public SpeechClient(AiProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(Math.max(10, properties.getStt().getTimeoutSeconds())));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public boolean isConfigured() {
        AiProperties.Stt cfg = properties.getStt();
        return properties.isEnabled() && cfg.isEnabled()
                && StringUtils.hasText(cfg.getBaseUrl()) && StringUtils.hasText(apiKey());
    }

    /**
     * 转写音频。
     *
     * @return 识别文本；识别失败返回 null（由调用方降级）
     */
    public String transcribe(byte[] audio, String filename, String contentType) {
        if (!isConfigured() || audio == null || audio.length == 0) {
            return null;
        }
        AiProperties.Stt cfg = properties.getStt();
        String baseUrl = cfg.getBaseUrl().replaceAll("/+$", "");
        String name = StringUtils.hasText(filename) ? filename : "audio.mp3";
        MediaType type = StringUtils.hasText(contentType)
                ? MediaType.parseMediaType(contentType)
                : MediaType.parseMediaType("audio/mpeg");

        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("file", new ByteArrayResource(audio) {
            @Override
            public String getFilename() {
                return name;
            }
        }).contentType(type);
        builder.part("model", cfg.getModel());
        builder.part("response_format", "json");

        long start = System.currentTimeMillis();
        String body = restClient.post()
                .uri(baseUrl + "/audio/transcriptions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(builder.build())
                .retrieve()
                .body(String.class);
        try {
            JsonNode root = objectMapper.readTree(body == null ? "{}" : body);
            String text = root.path("text").asText("");
            log.info("[AI-STT] 转写完成 {}KB 耗时 {}ms 文本长度={}", audio.length / 1024,
                    System.currentTimeMillis() - start, text.length());
            return StringUtils.hasText(text) ? text.trim() : null;
        } catch (Exception e) {
            log.warn("[AI-STT] 返回解析失败：{}", e.getMessage());
            return null;
        }
    }

    private String apiKey() {
        AiProperties.Stt cfg = properties.getStt();
        if (StringUtils.hasText(cfg.getApiKey())) {
            return cfg.getApiKey();
        }
        return properties.getApiKey();
    }
}
