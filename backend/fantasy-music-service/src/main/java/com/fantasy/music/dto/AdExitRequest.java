package com.fantasy.music.dto;

import lombok.Data;

/** 广告中途退出上报（SRS ADM-05）：未满 15 秒只记尝试，满 15 秒计一次有效播放 */
@Data
public class AdExitRequest {

    private Long adId;

    private Long songId;

    private Integer watchedSeconds;
}
