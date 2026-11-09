package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 一起听歌房间事件（JOIN / LEAVE / SONG / INVITE / CLOSE）。
 *
 * <p>房间页每次轮询都会带回自上次以来的新事件，用于提示「XXX 加入了房间」。</p>
 */
@Data
@TableName("t_listen_room_event")
public class ListenRoomEvent implements Serializable {

    public static final String ACTION_JOIN = "JOIN";
    public static final String ACTION_LEAVE = "LEAVE";
    public static final String ACTION_SONG = "SONG";
    public static final String ACTION_INVITE = "INVITE";
    public static final String ACTION_CLOSE = "CLOSE";
    public static final String ACTION_KICK = "KICK";
    public static final String ACTION_TRANSFER = "TRANSFER";
    public static final String ACTION_DANMAKU = "DANMAKU";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long roomId;

    private Long userId;

    private String action;

    private String detail;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
