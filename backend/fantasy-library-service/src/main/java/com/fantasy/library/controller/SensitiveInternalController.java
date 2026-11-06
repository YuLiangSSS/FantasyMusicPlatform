package com.fantasy.library.controller;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.result.Result;
import com.fantasy.library.service.SensitiveWordService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 敏感词校验内部接口（SRS BR-08）。
 *
 * <p>动态（music-service）与私信/资料（user-service）写入前调用，统一走本服务的词库与留痕，
 * 保证「一处维护词库、全站同一口径」。通过 {@code X-Internal-Key} 校验。</p>
 */
@RestController
@RequestMapping("/api/library/sensitive/internal")
@RequiredArgsConstructor
public class SensitiveInternalController {

    private final SensitiveWordService sensitiveWordService;

    @Value("${fantasy.internal.key}")
    private String internalKey;

    /** body: { userId?, scene, text } → { pass, hitWord } */
    @PostMapping("/check")
    public Result<Map<String, Object>> check(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestBody Map<String, Object> body) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        String scene = body == null || body.get("scene") == null ? "UNKNOWN" : String.valueOf(body.get("scene"));
        String text = body == null || body.get("text") == null ? null : String.valueOf(body.get("text"));
        Long userId = null;
        Object rawUser = body == null ? null : body.get("userId");
        if (rawUser instanceof Number n) {
            userId = n.longValue();
        } else if (rawUser != null && StringUtils.hasText(String.valueOf(rawUser))) {
            try {
                userId = Long.parseLong(String.valueOf(rawUser).trim());
            } catch (NumberFormatException ignored) {
                userId = null;
            }
        }
        Map<String, Object> result = new LinkedHashMap<>(sensitiveWordService.inspect(userId, scene, text));
        return Result.success(result);
    }
}
