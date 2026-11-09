package com.fantasy.ai.controller;

import com.fantasy.ai.client.ArkClient;
import com.fantasy.ai.client.SpeechClient;
import com.fantasy.ai.config.AiProperties;
import com.fantasy.ai.dto.AudioModerationResult;
import com.fantasy.ai.dto.LyricsRequest;
import com.fantasy.ai.dto.LyricsResult;
import com.fantasy.ai.dto.ModerationResult;
import com.fantasy.ai.service.AudioModerationService;
import com.fantasy.ai.service.LyricService;
import com.fantasy.ai.service.ModerationService;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI 能力接口。
 *
 * <p>全部需要登录（网关 /api/ai/** 不在白名单），避免被当成免费大模型接口刷。</p>
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiProperties properties;
    private final ArkClient arkClient;
    private final SpeechClient speechClient;
    private final ModerationService moderationService;
    private final AudioModerationService audioModerationService;
    private final LyricService lyricService;

    /** 健康检查：前端/运维用来确认 AI 是否可用（不会真实调用模型） */
    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("enabled", properties.isEnabled());
        data.put("configured", arkClient.isConfigured());
        data.put("sttConfigured", speechClient.isConfigured());
        data.put("model", properties.getModel());
        data.put("baseUrl", properties.getBaseUrl());
        data.put("moderationEnabled", properties.getModeration().isEnabled());
        data.put("dailyQuota", properties.getModeration().getDailyQuota());
        data.put("lyricsEnabled", properties.isEnabled() && arkClient.isConfigured());
        return Result.success(data);
    }

    /**
     * 内容安全语义复核：返回 SAFE / SUSPECT / VIOLATION / SKIPPED。
     * AI 不可用时返回 SKIPPED（放行），调用方据此决定是否拦截。
     */
    @PostMapping("/moderate")
    public Result<ModerationResult> moderate(@RequestBody ModerationRequest request) {
        Long userId = UserContext.getUserId();
        return Result.success(moderationService.moderate(userId, request.getScene(), request.getText()));
    }

    /**
     * 歌曲音频审核：敏感词库（标题/歌词/音频转写）+（可选）大模型语义复核。
     * 返回 VIOLATION 时前端应阻止发布。
     */
    @PostMapping("/moderate/audio")
    public Result<AudioModerationResult> moderateAudio(@RequestBody AudioModerationRequest request) {
        Long userId = UserContext.getUserId();
        return Result.success(audioModerationService.moderate(userId,
                request.getAudioUrl(), request.getTitle(), request.getLyric()));
    }

    /** 根据歌名 / 曲风 / 情绪生成 LRC 歌词（未配置大模型时模板兜底） */
    @PostMapping("/lyrics")
    public Result<LyricsResult> lyrics(@RequestBody LyricsRequest request) {
        return Result.success(lyricService.generate(UserContext.getUserId(), request));
    }

    @Data
    public static class ModerationRequest {
        /** 待检测文本 */
        private String text;
        /** 场景标识：COMMENT / MOMENT / PLAYLIST_NAME … */
        private String scene = "COMMENT";
    }

    @Data
    public static class AudioModerationRequest {
        /** 上传后的音频地址（/uploads/creator/song/xxx.mp3） */
        private String audioUrl;
        private String title;
        private String lyric;
    }
}
