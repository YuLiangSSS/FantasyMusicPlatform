package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 提现处理请求（管理员，SRS SET-02） */
@Data
public class WithdrawHandleRequest {

    /** PAY 打款完成 / REJECT 驳回 */
    @NotBlank(message = "请选择处理结果")
    @Size(max = 16, message = "处理结果过长")
    private String action;

    @Size(max = 200, message = "备注最多 200 字")
    private String note;
}
