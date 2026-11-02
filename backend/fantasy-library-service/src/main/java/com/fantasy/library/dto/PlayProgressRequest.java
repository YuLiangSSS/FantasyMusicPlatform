package com.fantasy.library.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class PlayProgressRequest {

    @NotNull(message = "歌曲ID不能为空")
    private Long songId;

    /** 已播放到的位置（秒） */
    @NotNull(message = "播放位置不能为空")
    @Min(value = 0, message = "播放位置不能为负")
    @Max(value = 86400, message = "播放位置不合法")
    private Integer position;

    /** 歌曲总时长（秒） */
    @Min(0)
    private Integer duration;
}
