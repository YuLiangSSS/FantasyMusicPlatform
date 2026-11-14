package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 歌手动态（MySQL：t_moment，SRS CRE-05「发布动态」）。
 *
 * <p>歌手在创作者中心发布图文动态，可关联自己的新歌；前台歌手主页与「动态流」展示。</p>
 */
@Data
@TableName("t_moment")
public class Moment {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 发布人（歌手账号） */
    private Long userId;

    /** 所属歌手 */
    private Long singerId;

    /** 歌手名快照（列表直接展示，避免逐条回查） */
    private String singerName;

    /** 正文：1~500 字 */
    private String content;

    /** 图片地址，逗号分隔，最多 9 张 */
    private String images;

    /** 媒体类型：IMAGE 图文 / VIDEO 视频（SRS CRE-05） */
    private String mediaType;

    /** 视频地址（mediaType=VIDEO 时必填） */
    private String videoUrl;

    /** 关联歌曲（可选） */
    private Long songId;

    /** 关联歌曲名快照 */
    private String songTitle;

    /** PUBLISHED / DELETED */
    private String status;

    /** 由数据库 DEFAULT CURRENT_TIMESTAMP 填 */
    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
