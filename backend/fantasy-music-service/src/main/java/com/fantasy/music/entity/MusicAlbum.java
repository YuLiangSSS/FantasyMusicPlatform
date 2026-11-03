package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 专辑（SVC-02），表 music_album。 */
@Data
@TableName("music_album")
public class MusicAlbum {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;
    private Long artistId;
    private String coverUrl;
    private LocalDate releaseDate;
    private String description;
    /** DRAFT / PUBLISHED / UNPUBLISHED */
    private String publishStatus;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
