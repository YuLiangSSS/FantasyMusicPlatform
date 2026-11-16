package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户负反馈（不感兴趣），MySQL：t_user_dislike
 */
@Data
@TableName("t_user_dislike")
public class UserDislike implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long songId;

    /** 提交时快照的歌手 ID，用于「频繁不感兴趣同一歌手」的降权 */
    private Long artistId;

    /** 屏蔽作用域：SONG（单曲）/ ARTIST（歌手） */
    private String scope;

    /** 失效时间：NULL 表示永久屏蔽 */
    private java.time.LocalDateTime expireTime;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
