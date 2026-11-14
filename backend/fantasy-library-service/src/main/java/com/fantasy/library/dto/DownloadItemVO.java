package com.fantasy.library.dto;

import com.fantasy.common.model.SongVO;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 下载记录条目（含歌曲信息与离线有效期状态）
 */
@Data
public class DownloadItemVO {

    private SongVO song;

    /** 有效期截止时间 */
    private LocalDateTime expireTime;

    /** 是否已过期（过期后需重新下载） */
    private Boolean expired;

    /** 剩余有效天数（向上取整，至少 1；已过期为 0） */
    private Integer remainingDays;

    /** 音质档位：STANDARD / HQ / LOSSLESS */
    private String quality;

    /** 是否永久（已购单曲不受会员到期影响） */
    private Boolean permanent;
}
