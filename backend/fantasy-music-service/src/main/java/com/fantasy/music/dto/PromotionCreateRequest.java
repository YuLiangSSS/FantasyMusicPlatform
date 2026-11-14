package com.fantasy.music.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/** 推广委托（SRS CRE-06） */
@Data
public class PromotionCreateRequest {

    @NotBlank(message = "请填写委托标题")
    @Size(max = 80, message = "标题最多 80 字")
    private String title;

    @NotNull(message = "请选择要推广的歌曲")
    private Long songId;

    /** 预算星币，至少 500 */
    @NotNull(message = "请填写推广预算")
    @Min(value = 500, message = "推广预算至少 500 星币")
    private Long budgetCoin;

    /** 投放开始日期 */
    @NotNull(message = "请选择投放开始日期")
    private LocalDate startDate;

    /** 投放结束日期 */
    @NotNull(message = "请选择投放结束日期")
    private LocalDate endDate;

    @Size(max = 200, message = "说明最多 200 字")
    private String note;
}
