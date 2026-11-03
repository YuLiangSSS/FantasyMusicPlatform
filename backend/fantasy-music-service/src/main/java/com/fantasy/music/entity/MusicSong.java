package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 歌曲（SVC-02）。对应表 music_song，含审核状态与发布状态。
 *
 * <p>对外读取仍然走 Redis（{@code fantasy:music:song:{id}}），本表是后台维护的事实来源；
 * 发布/下架时由 {@code CatalogIndexService} 同步 Redis。</p>
 */
@Data
@TableName("music_song")
public class MusicSong {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;
    private String subtitle;
    private Long artistId;
    private String artistName;
    private Long albumId;
    private String albumName;
    /** 曲风分类ID（music_category.id） */
    private Long categoryId;
    /** 曲风名（与 Redis 的 genre 索引一致） */
    private String genre;
    private String coverUrl;
    private String audioUrl;
    private Integer duration;
    private LocalDate releaseDate;
    private Long playCount;
    private Long favoriteCount;
    /** VIP 专属（SVC-03 播放权益；发布时写入 SongVO.vipOnly） */
    private Boolean vipOnly;
    private Integer trackNo;
    private String pinyin;
    private String initials;
    private Boolean hasLyric;
    /** DRAFT / PENDING / APPROVED / REJECTED */
    private String reviewStatus;
    /** DRAFT / PUBLISHED / UNPUBLISHED */
    private String publishStatus;
    private String auditRemark;
    private Long createBy;
    private Long updateBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
