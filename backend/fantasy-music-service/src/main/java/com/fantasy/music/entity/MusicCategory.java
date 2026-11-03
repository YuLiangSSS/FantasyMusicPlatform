package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 曲风分类（SVC-02），表 music_category，支持父子层级。 */
@Data
@TableName("music_category")
public class MusicCategory {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;
    private Long parentId;
    private Integer level;
    private Integer sortNo;
    /** ENABLED / DISABLED */
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
