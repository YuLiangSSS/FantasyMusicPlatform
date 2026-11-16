package com.fantasy.library.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 播放历史条目（SRS PLAY-06）：带记录 ID 便于单条删除。
 */
@Data
public class PlayHistoryItemVO {

    /** 播放记录 ID（单条删除用） */
    private Long id;
    private Long songId;
    private String title;
    private String artistName;
    private String coverUrl;
    /** 是否听完 */
    private Boolean completed;
    /** 播放时长（秒） */
    private Integer playDuration;
    private LocalDateTime createTime;
}
