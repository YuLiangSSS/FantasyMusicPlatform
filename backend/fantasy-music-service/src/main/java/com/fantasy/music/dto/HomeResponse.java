package com.fantasy.music.dto;

import com.fantasy.common.model.AlbumVO;
import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 首页聚合数据
 */
@Data
public class HomeResponse implements Serializable {

    private List<SongVO> banners;
    private List<SongVO> hotSongs;
    private List<SongVO> newSongs;
    private List<String> genres;
    private List<ArtistVO> artists;
    private List<AlbumVO> albums;
    private List<String> hotKeywords;
}
