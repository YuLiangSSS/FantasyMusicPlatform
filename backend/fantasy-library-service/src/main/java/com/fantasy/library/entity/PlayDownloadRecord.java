package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 歌曲下载记录（SVC-03 下载记录与离线有效期管理：每用户每歌一条，重复下载刷新有效期）
 */
@Data
@TableName("t_play_download_record")
public class PlayDownloadRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long songId;

    /** 离线有效期截止时间（VIP 30 天 / 普通 7 天，重新下载刷新） */
    private LocalDateTime expireTime;

    /** 音质档位：STANDARD / HQ / LOSSLESS（SRS VIP-04 音质 1~3 档） */
    private String quality;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
