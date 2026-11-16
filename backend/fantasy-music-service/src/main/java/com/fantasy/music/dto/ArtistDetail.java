package com.fantasy.music.dto;

import com.fantasy.common.model.AlbumVO;
import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class ArtistDetail implements Serializable {

    private ArtistVO artist;
    private List<SongVO> hotSongs;
    private List<AlbumVO> albums;
    /** 当前登录用户是否已关注该歌手；未登录时 false */
    private Boolean following = false;
}
