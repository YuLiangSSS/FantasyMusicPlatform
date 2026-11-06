package com.fantasy.library.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

/** 听歌周报（SRS REC-03）：最近 7 天的收听聚合 */
@Data
public class WeeklyReportVO {

    /** 统计区间（含首尾日期，yyyy-MM-dd） */
    private String startDate;
    private String endDate;

    /** 播放次数 / 完整听完次数 */
    private long playCount;
    private long completedCount;

    /** 总收听时长（分钟，向下取整）与秒数 */
    private long totalMinutes;
    private long totalSeconds;

    /** 听过的不同歌曲 / 歌手数 */
    private long uniqueSongs;
    private long uniqueArtists;

    /** 曲风分布（Top 5）：[{ name, count }] */
    private List<Map<String, Object>> topGenres;

    /** 歌手分布（Top 5）：[{ name, count }] */
    private List<Map<String, Object>> topArtists;

    /** 歌曲排行（Top 5）：[{ songId, title, artistName, count, minutes }] */
    private List<Map<String, Object>> topSongs;

    /** 每日分布：7 个点，[{ date, count, minutes }] */
    private List<Map<String, Object>> daily;
}
