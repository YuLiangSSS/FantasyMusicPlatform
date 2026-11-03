package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.time.LocalDate;

/** 曲库后台：专辑新增/编辑请求（SVC-02）。 */
@Data
public class AlbumSaveRequest {

    @NotBlank(message = "专辑名不能为空")
    private String name;

    private Long artistId;
    private String coverUrl;
    private LocalDate releaseDate;
    private String description;
    /** DRAFT / PUBLISHED / UNPUBLISHED */
    private String publishStatus;
}
