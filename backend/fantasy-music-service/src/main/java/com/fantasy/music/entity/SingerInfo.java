package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 歌手扩展资料（SVC-02），表 cre_singer_info。 */
@Data
@TableName("cre_singer_info")
public class SingerInfo {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联的用户ID：歌手本质是用户，多一个音乐人身份（纯曲库歌手为 null） */
    private Long userId;

    private String name;
    private String avatarUrl;
    private String coverUrl;
    private String bio;
    private String genre;
    private String region;
    private Long followerCount;
    private Integer songCount;
    private Integer albumCount;
    private String pinyin;
    private String initials;
    /** ENABLED / DISABLED */
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
