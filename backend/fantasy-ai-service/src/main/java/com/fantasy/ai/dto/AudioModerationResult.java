package com.fantasy.ai.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 音频审核结果。
 *
 * <p>level：SAFE 未发现问题 / SUSPECT 需人工复核 / VIOLATION 明确违规 / SKIPPED 无法完成审核（未配置模型或语音识别）。</p>
 */
@Data
public class AudioModerationResult {

    private String level = "SKIPPED";

    private List<String> categories = new ArrayList<>();

    private String reason = "";

    /** 命中的违规词（敏感词库） */
    private String hitWord;

    /** 语音识别出的歌词文本（未配置 STT 时为 null） */
    private String transcript;

    /** 本次审核依据：STT（音频转文字）/ TITLE_LYRIC（标题与歌词）/ SENSITIVE（词库命中）/ NONE */
    private String source = "NONE";

    private boolean sttUsed;

    private String model;

    private int checkedChars;

    private long latencyMs;
}
