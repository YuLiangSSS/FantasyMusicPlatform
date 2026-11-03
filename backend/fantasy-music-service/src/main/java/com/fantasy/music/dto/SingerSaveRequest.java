package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 曲库后台：歌手扩展资料新增/编辑请求（SVC-02）。 */
@Data
public class SingerSaveRequest {

    @NotBlank(message = "歌手名不能为空")
    private String name;

    private String avatarUrl;
    private String coverUrl;
    private String bio;
    private String genre;
    private String region;
    private String pinyin;
    private String initials;
    /** ENABLED / DISABLED */
    private String status;
}
