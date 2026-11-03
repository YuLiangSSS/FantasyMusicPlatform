package com.fantasy.music.dto;

import lombok.Data;

/** 审核/发布请求（SVC-02）：驳回时填写意见。 */
@Data
public class ReviewRequest {

    /** 审核意见 / 驳回理由 / 下架原因 */
    private String remark;
}
