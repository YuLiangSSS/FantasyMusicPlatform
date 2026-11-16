package com.fantasy.library.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 提交举报请求（SRS SOC-05） */
@Data
public class ReportCreateRequest {

    /** SONG / COMMENT / USER */
    @NotBlank(message = "请指定举报对象类型")
    @Size(max = 16, message = "举报对象类型过长")
    private String targetType;

    @NotNull(message = "请指定举报对象")
    private Long targetId;

    /** INFRINGE / PORN / ABUSE / SPAM / ILLEGAL / OTHER */
    @NotBlank(message = "请选择举报原因")
    @Size(max = 24, message = "举报原因过长")
    private String reason;

    @Size(max = 500, message = "补充说明最多 500 字")
    /** 说明至少 10 字（SRS SOC-05），由 service 统一校验 */
    private String detail;

    /** 举证材料截图（最多 3 张，先走通用图片上传拿到 URL） */
    @Size(max = 3, message = "举证材料最多 3 张")
    private List<String> evidenceUrls;
}
