package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 曲库后台：曲风分类新增/编辑请求（SVC-02）。 */
@Data
public class CategorySaveRequest {

    @NotBlank(message = "分类名不能为空")
    private String name;

    private Long parentId;
    private Integer sortNo;
    /** ENABLED / DISABLED，默认 ENABLED */
    private String status;
}
