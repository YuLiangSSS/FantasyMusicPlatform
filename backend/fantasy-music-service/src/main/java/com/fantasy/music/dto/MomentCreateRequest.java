package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 发布动态（SRS CRE-05） */
@Data
public class MomentCreateRequest {

    @NotBlank(message = "请填写动态内容")
    @Size(max = 1000, message = "正文最多 1000 字")
    private String content;

    /** 图片地址，最多 9 张 */
    @Size(max = 9, message = "最多上传 9 张图片")
    private List<String> images;

    /** 关联歌曲（可选，必须是自己的作品） */
    private Long songId;
}
