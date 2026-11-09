package com.fantasy.ai.controller;

import com.fantasy.ai.dto.AudioModerationResult;
import com.fantasy.ai.service.AudioModerationService;
import com.fantasy.common.result.Result;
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
 * AI 内部接口（仅供其它微服务调用，不走网关）：通过 X-Internal-Key 校验。
 *
 * <p>music-service 在歌手「提交审核」时调用本接口复核音频与歌词，命中违规词直接拒绝提交。</p>
 */
@RestController
@RequestMapping("/api/ai/internal")
@RequiredArgsConstructor
public class AiInternalController {

    private final AudioModerationService audioModerationService;

    @Value("${fantasy.internal.key:}")
    private String internalKey;

    /** body: { audioUrl?, title?, lyric? } → 审核结果 */
    @PostMapping("/moderate/audio")
    public Result<AudioModerationResult> moderateAudio(
            @RequestHeader(value = "X-Internal-Key", required = false) String key,
            @RequestBody Map<String, Object> body) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        Map<String, Object> request = body == null ? new LinkedHashMap<>() : body;
        return Result.success(audioModerationService.moderate(null,
                str(request, "audioUrl"), str(request, "title"), str(request, "lyric")));
    }

    private static String str(Map<String, Object> body, String key) {
        Object value = body.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
