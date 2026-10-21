package com.fantasy.common.model;

import lombok.Data;

import java.io.Serializable;

/**
 * 专辑信息
 */
@Data
public class AlbumVO implements Serializable {

    private Long id;
    private String title;
    private Long artistId;
    private String artistName;
    private String coverUrl;
    private String releaseDate;
    private String description;
    private Integer songCount = 0;
    private String pinyin;
}
