package com.fantasy.music.dto;

import com.fantasy.common.model.AlbumVO;
import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 搜索结果（歌曲 / 歌手 / 专辑 三合一）
 */
@Data
public class SearchResult implements Serializable {

    private String keyword;
    private String type;
    private long page;
    private long size;
    private long total;
    private List<SongVO> songs = List.of();
    private List<ArtistVO> artists = List.of();
    private List<AlbumVO> albums = List.of();
}
