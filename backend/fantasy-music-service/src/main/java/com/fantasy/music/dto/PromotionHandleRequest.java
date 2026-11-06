package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 推广委托审核（管理员，SRS CRE-06） */
@Data
public class PromotionHandleRequest {

    /** APPROVE 通过 / REJECT 驳回（驳回会退还预算） */
    @NotBlank(message = "请选择审核结果")
    @Size(max = 16, message = "审核结果过长")
    private String action;

    @Size(max = 200, message = "备注最多 200 字")
    private String handleNote;
}
