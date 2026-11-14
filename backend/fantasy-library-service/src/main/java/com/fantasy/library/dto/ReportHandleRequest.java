package com.fantasy.library.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 处理举报请求（SRS ADM-06） */
@Data
public class ReportHandleRequest {

    /** ACCEPT 举报成立 / REJECT 举报不成立 / VERIFY 进入核实 / MERGE 并入其他工单 */
    @NotBlank(message = "请选择处理结果")
    @Size(max = 16, message = "处理结果过长")
    private String action;

    @Size(max = 500, message = "处理备注最多 500 字")
    private String note;

    /** 合并处理时并入的主工单ID（action=MERGE 时必填） */
    private Long mergeIntoId;

    /** 处置动作：NONE 仅记录 / FREEZE_USER 冻结被举报用户 / FREEZE_SONG 冻结被举报歌曲 */
    @Size(max = 16, message = "处置动作过长")
    private String punishType;

    /** 冻结用户天数：0 表示永久，缺省 7 天 */
    @Min(value = 0, message = "冻结天数不能为负数")
    private Integer punishDays;
}
