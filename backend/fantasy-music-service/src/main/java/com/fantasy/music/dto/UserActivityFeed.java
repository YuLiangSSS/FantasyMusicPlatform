package com.fantasy.music.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 用户主页动态聚合（用户主页页面使用）。
 *
 * <p>把「音乐人身份 / 已发布作品 / 歌手动态」一次性返回，时间轴由前端与
 * 用户注册、乐评等事件合并排序。只含公开数据，不含草稿、审核中或已下架内容。</p>
 */
@Data
public class UserActivityFeed implements Serializable {

    /** 音乐人资料：非音乐人用户为 null */
    private SingerCard singer;

    /** 已发布作品（最新 20 首） */
    private List<SongItem> songs = new ArrayList<>();

    /** 发布的动态（最新 20 条） */
    private List<MomentItem> moments = new ArrayList<>();

    @Data
    public static class SingerCard implements Serializable {
        private Long id;
        private String name;
        private String avatarUrl;
        private String coverUrl;
        private String bio;
        private String genre;
        private String region;
        private Integer songCount;
        private Integer albumCount;
        private Long followerCount;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime createTime;
    }

    @Data
    public static class SongItem implements Serializable {
        private Long id;
        private String title;
        private String albumName;
        private String coverUrl;
        private String genre;
        private Integer duration;
        private Long playCount;
        private Integer songLevel;
        private String releaseDate;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime createTime;
    }

    @Data
    public static class MomentItem implements Serializable {
        private Long id;
        private String content;
        private List<String> images = new ArrayList<>();
        private Long songId;
        private String songTitle;
        private String singerName;
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
        private LocalDateTime createTime;
    }
}
