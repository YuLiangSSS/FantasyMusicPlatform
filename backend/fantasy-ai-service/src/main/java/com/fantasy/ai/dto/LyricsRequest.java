package com.fantasy.ai.dto;

import lombok.Data;

/** 歌词生成请求（创作者中心「发布新歌」里用） */
@Data
public class LyricsRequest {

    /** 歌名（必填） */
    private String title;

    /** 歌手名（选填）；填了才能按「歌名+歌手」精确检索原版歌词 */
    private String artist;

    /** 曲风，例如 华语流行 / 电子 / 民谣 */
    private String genre;

    /** 情绪或主题，例如 遗憾 / 重逢 / 深夜通话 */
    private String mood;

    /** 时长（秒），用于控制歌词长度 */
    private Integer duration;
}
