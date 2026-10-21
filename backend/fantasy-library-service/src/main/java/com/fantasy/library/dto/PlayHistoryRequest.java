package com.fantasy.library.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class PlayHistoryRequest {

    @NotNull(message = "歌曲ID不能为空")
    private Long songId;

    /** 是否完整听完 */
    private Boolean isCompleted = false;

    /** 实际播放时长（秒） */
    private Integer playDuration = 0;
}
