package com.fantasy.ai.service;

import com.fantasy.ai.client.ArkClient;
import com.fantasy.ai.client.MediaFetcher;
import com.fantasy.ai.client.SensitiveWordClient;
import com.fantasy.ai.client.SpeechClient;
import com.fantasy.ai.config.AiProperties;
import com.fantasy.ai.dto.AudioModerationResult;
import com.fantasy.ai.dto.ModerationResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 歌曲音频审核：常见违规词（敏感词库）+ 语音识别（可选）+ 大模型语义复核。
 *
 * <p>三道防线按成本从低到高依次执行，任一命中明确违规即返回 VIOLATION：
 * <ol>
 *     <li>标题 / 歌词文本过一遍 library-service 的敏感词库；</li>
 *     <li>配置了语音识别（Whisper 兼容接口）时，把音频转成文字，再查敏感词；</li>
 *     <li>配置了大模型时，对合并后的文本做语义复核（变体、谐音、导流等）。</li>
 * </ol>
 * 都没有配置时返回 SKIPPED，不误伤正常发布。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AudioModerationService {

    private static final String SCENE = "SONG_AUDIO";

    private final AiProperties properties;
    private final SpeechClient speechClient;
    private final MediaFetcher mediaFetcher;
    private final SensitiveWordClient sensitiveWordClient;
    private final ModerationService moderationService;
    private final ArkClient arkClient;

    /**
     * @param audioUrl 上传后的音频地址（/uploads/...），可为空
     * @param title    歌名
     * @param lyric    歌词（可为空）
     */
    public AudioModerationResult moderate(Long userId, String audioUrl, String title, String lyric) {
        long start = System.currentTimeMillis();
        AudioModerationResult result = new AudioModerationResult();
        String baseText = join(title, lyric);
        result.setCheckedChars(baseText.length());

        String hit = sensitiveWordClient.check(userId, SCENE, baseText);
        if (hit != null) {
            return violation(result, hit, baseText.length(), start, null);
        }

        String transcript = null;
        if (StringUtils.hasText(audioUrl) && speechClient.isConfigured()) {
            try {
                MediaFetcher.Fetched fetched = mediaFetcher.fetch(audioUrl);
                if (fetched != null) {
                    transcript = speechClient.transcribe(fetched.bytes(), fetched.filename(), fetched.contentType());
                }
            } catch (Exception e) {
                log.warn("[AI-音频审核] 语音识别失败，继续用文本审核：{}", e.getMessage());
            }
        }
        result.setSttUsed(StringUtils.hasText(transcript));
        if (StringUtils.hasText(transcript)) {
            result.setTranscript(transcript);
            String sttHit = sensitiveWordClient.check(userId, SCENE, transcript);
            if (sttHit != null) {
                return violation(result, sttHit, transcript.length(), start, transcript);
            }
        }

        String text = StringUtils.hasText(transcript) ? join(baseText, transcript) : baseText;
        if (!StringUtils.hasText(text)) {
            result.setLevel("SKIPPED");
            result.setReason("未配置语音识别，也没有标题/歌词文本，无法判断音频内容");
            result.setSource("NONE");
            result.setLatencyMs(System.currentTimeMillis() - start);
            return result;
        }

        if (!arkClient.isConfigured() || !properties.getModeration().isEnabled()) {
            result.setLevel("SKIPPED");
            result.setReason("AI 语义复核未配置，已用敏感词库检查（未发现违规词）");
            result.setSource(StringUtils.hasText(transcript) ? "STT" : "TITLE_LYRIC");
            result.setLatencyMs(System.currentTimeMillis() - start);
            return result;
        }

        ModerationResult semantic = moderationService.moderate(userId, SCENE, text);
        result.setModel(semantic.getModel());
        result.setSource(StringUtils.hasText(transcript) ? "STT" : "TITLE_LYRIC");
        result.setCategories(semantic.getCategories() == null ? new ArrayList<>() : new ArrayList<>(semantic.getCategories()));
        result.setLevel(semantic.getLevel());
        result.setReason(semantic.getReason());
        if ("SKIPPED".equals(semantic.getLevel())) {
            result.setReason(StringUtils.hasText(semantic.getReason())
                    ? semantic.getReason()
                    : "AI 暂不可用，已用敏感词库检查（未发现违规词）");
        }
        result.setLatencyMs(System.currentTimeMillis() - start);
        log.info("[AI-音频审核] user={} level={} source={} stt={} reason={}",
                userId, result.getLevel(), result.getSource(), result.isSttUsed(), result.getReason());
        return result;
    }

    private AudioModerationResult violation(AudioModerationResult result, String hit, int checkedChars,
                                            long start, String transcript) {
        result.setLevel("VIOLATION");
        result.setHitWord(StringUtils.hasText(hit) ? hit : "未知敏感词");
        result.setCategories(List.of("违规词"));
        result.setReason("命中违规词「" + result.getHitWord() + "」");
        result.setSource(StringUtils.hasText(transcript) ? "STT" : "SENSITIVE");
        result.setCheckedChars(checkedChars);
        result.setLatencyMs(System.currentTimeMillis() - start);
        log.info("[AI-音频审核] 命中敏感词：{}", result.getHitWord());
        return result;
    }

    private static String join(String first, String second) {
        Set<String> parts = new LinkedHashSet<>();
        if (StringUtils.hasText(first)) {
            parts.add(first.trim());
        }
        if (StringUtils.hasText(second)) {
            parts.add(second.trim());
        }
        return String.join("\n", parts);
    }
}
