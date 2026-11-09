package com.fantasy.library.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/** 推荐曝光上报（SVC-10 效果回写）：前端展示一批推荐就上报一次 */
@Data
public class ExposureRequest {

    @NotEmpty(message = "请提供本轮展示的歌曲ID")
    private List<Long> songIds;

    /** GUESS / PLAYLIST / HOME，默认 GUESS */
    private String scene;
}
