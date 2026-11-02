package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 播放进度持久化（SVC-03 进度持久化：每个用户每首歌一条，续播恢复）
 */
@Data
@TableName("t_play_progress")
public class PlayProgress {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long songId;

    /** 已播放到的位置（秒） */
    private Integer positionSec;

    /** 歌曲总时长（秒），冗余存储便于前端恢复时校验 */
    private Integer durationSec;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
