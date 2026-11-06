package com.fantasy.library.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 处理举报请求（SRS ADM-06） */
@Data
public class ReportHandleRequest {

    /** ACCEPT 举报成立 / REJECT 举报不成立 */
    @NotBlank(message = "请选择处理结果")
    @Size(max = 16, message = "处理结果过长")
    private String action;

    @Size(max = 500, message = "处理备注最多 500 字")
    private String note;
}
