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
    /** 语种（SRS CRE-02）：国语/粤语/英语/日语/韩语/纯音乐等 */
    private String language;
    private String coverUrl;
    private String audioUrl;
    private Integer duration;
    private LocalDate releaseDate;
    private Long playCount;
    private Long favoriteCount;
    /** 曲目级别：0 免费 / 1 会员 / 2 超级会员 / 3 收费单曲（SRS song_level） */
    private Integer songLevel;
    /** 收费单曲价格（星币，song_level=3 时有效） */
    private Long priceCoin;
    /** 每首歌的试听时长（秒，默认 30；无权益时只下发前 N 秒） */
    private Integer freeTrialSeconds;
    /** 兼容字段：等价于 songLevel ∈ {1,2}，保留给旧前端与旧数据 */
    private Boolean vipOnly;
    private Integer trackNo;
    private String pinyin;
    private String initials;
    private Boolean hasLyric;
    /** DRAFT / PENDING / APPROVED / REJECTED */
    private String reviewStatus;
    /** DRAFT / PUBLISHED / UNPUBLISHED */
    private String publishStatus;
    /** 冻结状态：0 正常 / 1 已冻结（冻结后从曲库与检索中移除，不可播放） */
    private Integer freezeStatus;
    private String freezeReason;
    private LocalDateTime freezeTime;
    private Long freezeBy;
    private String auditRemark;
    private Long createBy;
    private Long updateBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
