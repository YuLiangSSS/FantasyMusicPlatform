package com.fantasy.library.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class PlaylistUpdateRequest {

    @Size(min = 1, max = 30, message = "歌单名称长度为 1-30 个字符")
    private String name;

    @Size(max = 200, message = "歌单简介最多 200 个字符")
    private String description;

    private Boolean isPublic;

    @Size(max = 255, message = "封面地址过长")
    private String coverUrl;
}
