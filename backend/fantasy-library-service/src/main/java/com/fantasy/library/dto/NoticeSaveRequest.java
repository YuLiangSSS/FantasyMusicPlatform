package com.fantasy.library.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 管理员公告 / 信息推送（SRS ADM-04） */
@Data
public class NoticeSaveRequest {

    @NotBlank(message = "请填写公告标题")
    @Size(min = 2, max = 64, message = "标题需 2~64 字")
    private String title;

    @NotBlank(message = "请填写公告内容")
    @Size(max = 2000, message = "内容最多 2000 字")
    private String content;

    /** system / activity / audit / vip / interact */
    @Size(max = 16, message = "公告类型过长")
    private String noticeType;

    /** ALL 全体 / USER 普通用户 / CREATOR 音乐创作者 / SPECIFIED 指定用户 */
    @NotBlank(message = "请选择推送对象")
    @Size(max = 16, message = "推送对象过长")
    private String targetGroup;

    /** 指定用户 ID（targetGroup=SPECIFIED 时必填，最多 500 人） */
    private List<Long> targetUserIds;

    /** 有效期天数，0 表示长期有效 */
    private Integer expireDays;
}
