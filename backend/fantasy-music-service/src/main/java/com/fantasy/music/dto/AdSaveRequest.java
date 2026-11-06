package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 广告素材新增 / 编辑（后台，SRS ADM-05） */
@Data
public class AdSaveRequest {

    @NotBlank(message = "请填写广告标题")
    @Size(max = 80, message = "标题最多 80 字")
    private String title;

    @Size(max = 80, message = "广告主名称最多 80 字")
    private String advertiser;

    @Size(max = 255, message = "素材地址过长")
    private String coverUrl;

    @Size(max = 255, message = "跳转地址过长")
    private String linkUrl;

    /** 观看时长（秒），前端展示倒计时，最少 15 秒 */
    private Integer durationSeconds;

    /** ENABLED / DISABLED */
    @Size(max = 16, message = "状态过长")
    private String status;

    private Integer weight;
}
