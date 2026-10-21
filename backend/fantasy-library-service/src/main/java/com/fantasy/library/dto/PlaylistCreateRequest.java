package com.fantasy.library.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class PlaylistCreateRequest {

    @NotBlank(message = "请输入歌单名称")
    @Size(max = 30, message = "歌单名称最多 30 个字符")
    private String name;

    @Size(max = 200, message = "歌单简介最多 200 个字符")
    private String description;

    private Boolean isPublic = true;
}
