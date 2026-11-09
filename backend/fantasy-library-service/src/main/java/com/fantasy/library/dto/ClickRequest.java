package com.fantasy.library.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 推荐点击/播放回写（SVC-10 效果回写） */
@Data
public class ClickRequest {

    @NotNull(message = "歌曲ID不能为空")
    private Long songId;

    /** GUESS / PLAYLIST / HOME，默认 GUESS */
    private String scene;

    /** 曝光时返回的批次号，便于把点击归属到同一批 */
    private String batchId;
}
