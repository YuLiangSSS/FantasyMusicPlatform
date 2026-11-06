package com.fantasy.music.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 看广告解锁单曲（SRS VIP-05） */
@Data
public class AdUnlockRequest {

    @NotNull(message = "请指定歌曲")
    private Long songId;

    private Long adId;

    /** 客户端上报的实际观看秒数，后端要求 ≥15 */
    @NotNull(message = "缺少观看时长")
    private Integer watchedSeconds;
}
