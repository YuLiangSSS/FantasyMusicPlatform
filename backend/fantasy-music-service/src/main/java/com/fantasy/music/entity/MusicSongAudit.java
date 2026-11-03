package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 曲库审核 / 发布操作记录（SVC-02）。
 *
 * <p>需求里这条链路挂在 admin-service 下；项目没有 admin 服务，
 * 记录落在 music-service 的 music_song_audit，由后台接口写入。</p>
 */
@Data
@TableName("music_song_audit")
public class MusicSongAudit {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long songId;
    /** SUBMIT / APPROVE / REJECT / PUBLISH / UNPUBLISH */
    private String action;
    private String fromReviewStatus;
    private String toReviewStatus;
    private String fromPublishStatus;
    private String toPublishStatus;
    private Long operatorId;
    private String operatorName;
    private String remark;
    private LocalDateTime createTime;
}
