package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 周听歌报告快照（SVC-10：rec_listen_report）。
 *
 * <p>原来周报每次请求实时聚合，看不到历史。现在 weekly() 会顺手把当周快照 upsert 进来，
 * 定时任务再补算上周，于是可以查「往期周报」。</p>
 */
@Data
@TableName("rec_listen_report")
public class RecListenReport {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private LocalDate weekStart;
    private LocalDate weekEnd;
    private Integer playCount;
    private Integer completedCount;
    private Long totalSeconds;
    private Integer uniqueSongs;
    private Integer uniqueArtists;
    private Long topSongId;
    private Long topArtistId;
    private String topGenre;
    /** 完整周报 JSON 快照 */
    private String summaryJson;
    private LocalDateTime createTime;
}
