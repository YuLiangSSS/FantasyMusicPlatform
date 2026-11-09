package com.fantasy.ai.client;

import com.fantasy.ai.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Locale;

/**
 * 下载用户上传的音频文件（只允许 {@code /uploads/} 下的路径，避免被当成任意 SSRF 跳板）。
 */
@Slf4j
@Component
public class MediaFetcher {

    private final AiProperties properties;
    private final RestClient restClient;

    public MediaFetcher(AiProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /**
     * 按 audioUrl 下载音频；地址非法或文件过大返回 null。
     */
    public Fetched fetch(String audioUrl) {
        if (!StringUtils.hasText(audioUrl) || !audioUrl.startsWith("/uploads/")) {
            log.warn("[AI-音频] 非法音频地址：{}", audioUrl);
            return null;
        }
        String base = properties.getMediaBaseUrl().replaceAll("/+$", "");
        byte[] bytes = restClient.get().uri(base + audioUrl).retrieve().body(byte[].class);
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        long maxBytes = (long) properties.getStt().getMaxAudioMb() * 1024 * 1024;
        if (bytes.length > maxBytes) {
            log.warn("[AI-音频] 音频过大 {}MB，超过上限 {}MB", bytes.length / 1024 / 1024, properties.getStt().getMaxAudioMb());
            return null;
        }
        String filename = audioUrl.substring(audioUrl.lastIndexOf('/') + 1);
        return new Fetched(bytes, filename, contentType(filename));
    }

    private static String contentType(String filename) {
        String ext = filename.contains(".") ? filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        return switch (ext) {
            case "mp3" -> "audio/mpeg";
            case "wav" -> "audio/wav";
            case "ogg", "oga", "opus" -> "audio/ogg";
            case "flac" -> "audio/flac";
            case "m4a", "mp4" -> "audio/mp4";
            case "aac" -> "audio/aac";
            case "webm" -> "audio/webm";
            case "aiff", "aif" -> "audio/aiff";
            default -> "application/octet-stream";
        };
    }

    /** 下载结果 */
    public record Fetched(byte[] bytes, String filename, String contentType) {
    }
}
