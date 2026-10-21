package com.fantasy.music.dto;

import com.fantasy.common.model.AlbumVO;
import com.fantasy.common.model.SongVO;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class AlbumDetail implements Serializable {

    private AlbumVO album;
    private List<SongVO> songs;
}
