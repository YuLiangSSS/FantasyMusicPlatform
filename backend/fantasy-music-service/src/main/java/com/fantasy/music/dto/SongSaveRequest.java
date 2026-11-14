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
    /** 语种（SRS CRE-02） */
    private String language;
    private String coverUrl;
    private String audioUrl;
    private Integer duration;
    private LocalDate releaseDate;
    private Integer trackNo;
    private String pinyin;
    private String initials;
    private Boolean hasLyric;
    /** VIP 专属（兼容字段；等价于 songLevel ∈ {1,2}） */
    private Boolean vipOnly;
    /** 曲目级别（SRS song_level）：0 免费 / 1 会员 / 2 超级会员 / 3 收费单曲 */
    private Integer songLevel;
    /** 收费单曲价格（星币）；songLevel=3 时必填且 > 0 */
    private Long priceCoin;
    /** 每首歌的试听时长（秒，默认 30，范围 5~300） */
    private Integer freeTrialSeconds;
    /** 标签，整表覆盖 */
    private List<String> tags;
    /** 歌词（LRC）；null 表示不改，空串表示清空 */
    private String lyric;
}
