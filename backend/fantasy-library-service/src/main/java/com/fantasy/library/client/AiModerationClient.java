package com.fantasy.library.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.security.IdentitySigner;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 调用 AI 服务做内容安全语义复核（第二道防线）。
 *
 * <p>原则：**失败一律放行**。AI 服务没启动、没配密钥、超时、返回异常，
 * 都不能影响用户正常发评论——敏感词库那道同步校验已经拦掉明显违规。</p>
 */
@Slf4j
@Component
public class AiModerationClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${fantasy.ai.moderation.enabled:true}")
    private boolean enabled;

    /**
     * ASYNC（默认）：异步复核，用户发布零等待，命中违规只记日志；
     * SYNC：同步复核，命中违规直接拒绝发布（会给发布增加 1~4 秒延迟）。
     */
    @Value("${fantasy.ai.moderation.mode:ASYNC}")
    private String mode;

    @Value("${fantasy.ai.moderation.url:http://127.0.0.1:8084/api/ai/moderate}")
    private String url;

    @Value("${fantasy.internal.key:}")
    private String internalKey;

    public AiModerationClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(500));
        // 模型正常 1~2.5 秒出结论；给 3.5 秒余量，超时才降级放行
        factory.setReadTimeout(Duration.ofMillis(3500));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /** 连续失败多少次后熔断 */
    private static final int FAILURE_THRESHOLD = 2;
    /** 熔断时长（毫秒），期间直接放行不再请求 */
    private static final long OPEN_MILLIS = 60_000L;

    /** 单线程异步复核，量不大，避免占用业务线程池 */
    private static final java.util.concurrent.ExecutorService EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "ai-moderation");
                t.setDaemon(true);
                return t;
            });

    private final java.util.concurrent.atomic.AtomicInteger failures = new java.util.concurrent.atomic.AtomicInteger();
    private volatile long openUntil = 0L;

    /**
     * @return true = 放行；false = 明确违规，应拒绝（仅 SYNC 模式可能返回 false）
     */
    public boolean allow(Long userId, String scene, String text) {
        if (!enabled || !StringUtils.hasText(text)) {
            return true;
        }
        if ("SYNC".equalsIgnoreCase(mode)) {
            return allowNow(userId, scene, text);
        }
        // 异步：不阻塞发布，违规只记日志（后续可接审核队列/自动隐藏）
        try {
            EXECUTOR.execute(() -> allowNow(userId, scene, text));
        } catch (Exception e) {
            log.debug("[AI复核] 任务提交失败，跳过：{}", e.getMessage());
        }
        return true;
    }

    private boolean allowNow(Long userId, String scene, String text) {
        if (System.currentTimeMillis() < openUntil) {
            return true;
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("text", text);
            payload.put("scene", scene);

            String body = restClient.post()
                    .uri(url)
                    .headers(headers -> {
                        headers.setContentType(MediaType.APPLICATION_JSON);
                        applyIdentity(headers, userId);
                    })
                    .body(payload)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(body);
            int code = root.path("code").asInt(200);
            if (code != 200) {
                log.debug("[AI复核] 服务返回 code={}，放行", code);
                markFailure();
                return true;
            }
            failures.set(0);
            String level = root.path("data").path("level").asText("SKIPPED");
            if ("VIOLATION".equals(level)) {
                log.info("[AI复核] 命中违规 user={} scene={} reason={}", userId, scene,
                        root.path("data").path("reason").asText(""));
                return false;
            }
            return true;
        } catch (Exception e) {
            // 超时 / 连接失败 / 解析失败：一律放行
            log.debug("[AI复核] 调用失败，放行：{}", e.getMessage());
            markFailure();
            return true;
        }
    }

    /** 连续失败则短暂熔断，避免每条评论都白等超时 */
    private void markFailure() {
        if (failures.incrementAndGet() >= FAILURE_THRESHOLD) {
            openUntil = System.currentTimeMillis() + OPEN_MILLIS;
            failures.set(0);
            log.warn("[AI复核] 连续失败，熔断 {} 秒（期间直接放行）", OPEN_MILLIS / 1000);
        }
    }

    /** 带上内部签名头，AI 服务才能识别调用者（用于按用户限量） */
    private void applyIdentity(HttpHeaders headers, Long userId) {
        if (userId == null || !StringUtils.hasText(internalKey)) {
            return;
        }
        long ts = IdentitySigner.nowSeconds();
        String signature = IdentitySigner.sign(internalKey, userId, "internal", "USER", ts);
        headers.set(CommonConstants.HEADER_USER_ID, String.valueOf(userId));
        headers.set(CommonConstants.HEADER_USERNAME, "internal");
        headers.set(CommonConstants.HEADER_ROLE, "USER");
        headers.set(CommonConstants.HEADER_USER_TS, String.valueOf(ts));
        headers.set(CommonConstants.HEADER_USER_SIGN, signature);
    }
}
