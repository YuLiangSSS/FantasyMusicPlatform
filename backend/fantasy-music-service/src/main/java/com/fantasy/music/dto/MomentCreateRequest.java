package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 发布动态（SRS CRE-05：图文 / 视频，正文 ≤500 字，可关联本人已发布作品） */
@Data
public class MomentCreateRequest {

    @NotBlank(message = "请填写动态内容")
    @Size(max = 500, message = "正文最多 500 字")
    private String content;

    /** 图片地址，最多 9 张 */
    @Size(max = 9, message = "最多上传 9 张图片")
    private List<String> images;

    /** 媒体类型：IMAGE（默认）/ VIDEO */
    @Size(max = 16, message = "媒体类型不合法")
    private String mediaType;

    /** 视频地址（mediaType=VIDEO 时必填） */
    @Size(max = 500, message = "视频地址过长")
    private String videoUrl;

    /** 关联歌曲（可选，必须是自己的作品） */
    private Long songId;
}
