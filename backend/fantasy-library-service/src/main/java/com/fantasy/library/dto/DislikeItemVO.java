package com.fantasy.library.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 「不感兴趣 / 屏蔽列表」条目（SRS PL-02）：展示被屏蔽的歌曲及其恢复入口。
 */
@Data
public class DislikeItemVO {

    private Long id;
    private Long songId;
    private String title;
    private String artistName;
    private String coverUrl;
    /** 屏蔽作用域：SONG / ARTIST */
    private String scope;
    /** 失效时间（NULL=永久） */
    private LocalDateTime expireTime;
    private LocalDateTime createTime;
}
