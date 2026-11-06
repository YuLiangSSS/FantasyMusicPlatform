package com.fantasy.common.model;

import lombok.Data;

import java.io.Serializable;

/**
 * 歌手信息
 */
@Data
public class ArtistVO implements Serializable {

    private Long id;
    /** 关联的用户ID：歌手本质是用户，多一个音乐人身份（纯曲库歌手为 null） */
    private Long userId;
    private String name;
    private String avatarUrl;
    private String coverUrl;
    private String bio;
    private String genre;
    private String region;
    private Integer songCount = 0;
    private Integer albumCount = 0;
    private Long followerCount = 0L;
    private String pinyin;
    private String initials;
}
