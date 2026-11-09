package com.fantasy.music.dto;

import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.SongAiAudit;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 曲库后台：歌曲详情（歌曲本体 + 标签 + 歌词 + AI 自动审核记录）。 */
@Data
public class SongAdminVO {

    private MusicSong song;
    private List<String> tags = new ArrayList<>();
    private String lyric;

    /** AI 自动审核记录（音乐人提交审核时生成，新的在前） */
    private List<SongAiAudit> aiAudits = new ArrayList<>();
}
