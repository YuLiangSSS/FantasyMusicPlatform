package com.fantasy.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 提交申诉请求
 */
@Data
public class AppealCreateRequest {

    @NotBlank(message = "申诉理由不能为空")
    @Size(min = 10, max = 500, message = "申诉理由需在 10-500 字之间")
    private String reason;

    /** 凭证图片URL列表（最多 3 张，由 /appeals/evidence 上传后回填） */
    private List<String> evidenceUrls;
}
