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
    private String coverUrl;
    private Boolean isPublic;
    private Integer songCount;
    private Long playCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
