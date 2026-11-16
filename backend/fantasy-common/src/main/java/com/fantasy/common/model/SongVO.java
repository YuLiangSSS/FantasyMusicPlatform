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
    /** 语种（SRS CRE-02） */
    private String language;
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
    /** 曲目级别：0 免费 / 1 会员 / 2 超级会员 / 3 收费单曲（SRS song_level） */
    private Integer songLevel = 0;
    /** 收费单曲价格（星币，songLevel=3 时有效） */
    private Long priceCoin = 0L;
    /** 每首歌的试听时长（秒，默认 30） */
    private Integer freeTrialSeconds = 30;
    /** 会员以上（0/1 之外）——为兼容旧前端保留，等价于 songLevel ∈ {1,2} */
    private Boolean vipOnly = false;
    /** 冻结状态：0 正常 / 1 已冻结（冻结歌曲不可收藏、不可播放，检索排除） */
    private Integer freezeStatus = 0;
    /** 当前用户是否可完整播放（SRS PLAY-01 检索结果标记；按权益计算，未登录按免费歌可播） */
    private Boolean playable;
}
