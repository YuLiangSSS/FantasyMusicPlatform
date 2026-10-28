package com.fantasy.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员处理申诉请求
 */
@Data
public class AppealHandleRequest {

    @NotNull(message = "处理结果不能为空")
    private Boolean approve;

    /** 驳回时必填 */
    @Size(max = 200, message = "驳回理由最多 200 字")
    private String rejectReason;
}
