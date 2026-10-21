package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 播放行为记录（为后续「猜你喜欢」「听歌统计」预留）
 */
@Data
@TableName("t_play_history")
public class PlayHistory {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long songId;

    /** PLAY 播放 / FAVORITE 收藏 / LIKE 点赞 */
    private String actionType;

    private Boolean isCompleted;

    private Integer playDuration;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
