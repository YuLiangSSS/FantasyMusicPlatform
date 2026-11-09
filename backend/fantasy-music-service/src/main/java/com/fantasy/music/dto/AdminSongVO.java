package com.fantasy.music.dto;

import com.fantasy.music.entity.MusicSong;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 曲库后台的歌曲列表行：歌曲本体 + 最近一次 AI 审核结果（平台只看记录和结果）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AdminSongVO extends MusicSong {

    private Long aiAuditId;

    /** SAFE / SUSPECT / VIOLATION / SKIPPED，从未审核过时为 null */
    private String aiAuditLevel;

    private String aiAuditReason;

    private LocalDateTime aiAuditTime;
}
