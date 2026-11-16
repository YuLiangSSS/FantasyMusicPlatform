package com.fantasy.library.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
public class PlaylistVO implements Serializable {

    private Long id;
    private Long userId;
    private String name;
    private String description;
    /** 标签（SRS PL-03，最多 3 个） */
    private java.util.List<String> tags;
    private String coverUrl;
    private Boolean isPublic;
    private Integer songCount;
    private Long playCount;
    /** 收藏数（SVC-04 歌单收藏） */
    private Long favoriteCount;
    /** 当前用户是否已收藏该歌单（仅详情/收藏列表中回填，列表接口可能为 null） */
    private Boolean favorited;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
