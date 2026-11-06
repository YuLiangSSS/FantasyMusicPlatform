package com.fantasy.music.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 推广委托（SRS CRE-06） */
@Data
public class PromotionCreateRequest {

    @NotBlank(message = "请填写委托标题")
    @Size(max = 80, message = "标题最多 80 字")
    private String title;

    @NotNull(message = "请选择要推广的歌曲")
    private Long songId;

    /** 预算星币，至少 100 */
    @NotNull(message = "请填写推广预算")
    @Min(value = 100, message = "推广预算至少 100 星币")
    private Long budgetCoin;

    @Size(max = 200, message = "说明最多 200 字")
    private String note;
}
