package com.fantasy.library.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class PlaylistCreateRequest {

    @NotBlank(message = "请输入歌单名称")
    @Size(max = 30, message = "歌单名称最多 30 个字符")
    private String name;

    @Size(max = 200, message = "歌单简介最多 200 个字符")
    private String description;

    private Boolean isPublic = true;

    /** 封面（本地图片上传返回的 URL，可选；不传则取首曲封面） */
    @Size(max = 255, message = "封面地址过长")
    private String coverUrl;

    /** 标签（最多 3 个，SRS PL-03） */
    @Size(max = 3, message = "最多设置 3 个标签")
    private List<String> tags;
}
