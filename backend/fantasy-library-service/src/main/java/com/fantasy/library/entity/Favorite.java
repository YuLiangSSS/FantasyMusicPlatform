package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_favorite")
public class Favorite {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private Long songId;

    /** 收藏来源场景：SEARCH / RECOMMEND / PLAYLIST / PLAYER / OTHER */
    private String sourceScene;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
