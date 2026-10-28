package com.fantasy.library.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员发布公告请求
 */
@Data
public class AnnouncementCreateRequest {

    @NotBlank(message = "公告标题不能为空")
    @Size(max = 100, message = "公告标题最多 100 字")
    private String title;

    @NotBlank(message = "公告内容不能为空")
    @Size(max = 500, message = "公告内容最多 500 字")
    private String content;

    /** 有效期天数：null 或 0 表示长期有效 */
    @Min(value = 0, message = "有效期不能为负数")
    @Max(value = 365, message = "有效期最多 365 天")
    private Integer expireDays;
}
