package com.fantasy.music.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 修改分成规则（SRS SET-03，管理员） */
@Data
public class ShareRuleUpdateRequest {

    @NotNull(message = "分成比例不能为空")
    @Min(value = 0, message = "分成比例不能小于 0")
    @Max(value = 100, message = "分成比例不能大于 100")
    private Integer ratePercent;

    @Size(max = 200, message = "规则说明不能超过 200 字")
    private String description;
}
