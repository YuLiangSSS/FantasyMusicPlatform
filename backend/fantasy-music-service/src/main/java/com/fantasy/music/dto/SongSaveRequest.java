package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/** 曲库后台：新增/编辑歌曲请求（SVC-02）。 */
@Data
public class SongSaveRequest {

    @NotBlank(message = "歌名不能为空")
    private String title;

    private String subtitle;
    private Long artistId;
    private Long albumId;
    /** 曲风分类（music_category.id）；为空时用 genre 字段 */
    private Long categoryId;
    /** 曲风名；为空且传了 categoryId 时自动取分类名 */
    private String genre;
    private String coverUrl;
    private String audioUrl;
    private Integer duration;
    private LocalDate releaseDate;
    private Integer trackNo;
    private String pinyin;
    private String initials;
    private Boolean hasLyric;
    /** VIP 专属（发布后前台需要 VIP 才能完整播放） */
    private Boolean vipOnly;
    /** 标签，整表覆盖 */
    private List<String> tags;
    /** 歌词（LRC）；null 表示不改，空串表示清空 */
    private String lyric;
}
