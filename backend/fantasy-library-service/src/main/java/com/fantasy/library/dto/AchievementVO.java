package com.fantasy.library.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 成就展示（SRS REC-04）：含进度与解锁状态 */
@Data
public class AchievementVO {

    private Long id;
    private String code;
    private String name;
    private String description;
    private String icon;
    /** 统计口径：PLAY_COUNT / LISTEN_MINUTES / FAVORITE_COUNT / COMMENT_COUNT / GENRE_COUNT / ARTIST_COUNT */
    private String metric;
    private Long threshold;
    /** 当前进度（不超过门槛） */
    private Long progress;
    private Boolean unlocked;
    private LocalDateTime unlockedAt;
}
