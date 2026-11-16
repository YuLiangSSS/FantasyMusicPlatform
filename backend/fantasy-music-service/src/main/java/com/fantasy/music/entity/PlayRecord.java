package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 播放流水（SRS PLAY-02）：逐次有效播放记录，作为播放量与收益结算依据。
 */
@Data
@TableName("t_play_record")
public class PlayRecord implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long songId;

    /** 歌手ID（快照，便于结算） */
    private Long singerId;

    /** 播放音质档位 */
    private String quality;

    /** 本次有效播放秒数 */
    private Integer playedSeconds;

    /** 是否构成有效播放（≥30% 时长） */
    private Boolean isValidPlay;

    /** 是否为试听（试听不计播放量/收益） */
    private Boolean isPreview;

    /** 是否已纳入结算 */
    private Boolean settled;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
