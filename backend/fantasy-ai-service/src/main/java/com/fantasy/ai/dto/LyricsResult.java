package com.fantasy.ai.dto;

import lombok.Data;

/** 歌词生成结果：lyrics 为 LRC 文本，可直接存进歌曲歌词 */
@Data
public class LyricsResult {

    private String lyrics = "";

    /** 使用的模型；模板生成时为 template */
    private String model;

    /** true 表示未配置大模型，用模板兜底生成 */
    private boolean fallback;

    private long latencyMs;
}
