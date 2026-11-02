package com.fantasy.common.model;

import lombok.Data;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 歌曲信息（存放在 Redis 中）
 */
@Data
public class SongVO implements Serializable {

    private Long id;
    private String title;
    private String subtitle;
    private Long artistId;
    private String artistName;
    private Long albumId;
    private String albumName;
    private String coverUrl;
    private String audioUrl;
    /** 时长：秒 */
    private Integer duration;
    private String genre;
    private List<String> tags = new ArrayList<>();
    /** 发行日期 yyyy-MM-dd */
    private String releaseDate;
    private Long playCount = 0L;
    private Long favoriteCount = 0L;
    private Integer trackNo = 1;
    /** 标题全拼，用于拼音搜索 */
    private String pinyin;
    /** 标题首字母，用于拼音搜索 */
    private String initials;
    private Boolean hasLyric = true;
    /** VIP 专属：非 VIP 仅可试听片段（播放权益判定由 music-service /play 下发） */
    private Boolean vipOnly = false;
}
