package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 一起听歌房间。
 *
 * <p>房间内共享一首歌与播放状态：房主（owner）负责换歌、播放/暂停，
 * 成员的进度 = position_sec + （playing 时）当前时间 - state_time，用于对齐。</p>
 */
@Data
@TableName("t_listen_room")
public class ListenRoom implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 房间号（6 位数字，可分享给好友） */
    private String roomNo;

    private Long ownerId;

    private String title;

    /** 当前一起听的歌曲（fantasy-music-service 的歌曲 ID） */
    private Long songId;

    /** 1 正在播放 / 0 暂停 */
    private Integer playing;

    /** 上报进度对应的时间点（用于推算实时进度） */
    private Integer positionSec;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime stateTime;

    /** OPEN 进行中 / CLOSED 已关闭 */
    private String status;

    /** 房间人数上限（房主可调，2~12） */
    private Integer memberLimit;

    /** 绑定的歌单（SRS REC-01）：NULL 表示单曲模式 */
    private Long playlistId;

    private String playlistTitle;

    /** 歌单歌曲ID，逗号分隔，按播放顺序 */
    private String playlistSongIds;

    /** 当前播放到第几首（从 0 开始） */
    private Integer playlistIndex;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
}
