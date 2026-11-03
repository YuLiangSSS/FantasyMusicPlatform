package com.fantasy.music.dto;

import com.fantasy.music.entity.MusicSong;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 曲库后台：歌曲详情（歌曲本体 + 标签 + 歌词）。 */
@Data
public class SongAdminVO {

    private MusicSong song;
    private List<String> tags = new ArrayList<>();
    private String lyric;
}
