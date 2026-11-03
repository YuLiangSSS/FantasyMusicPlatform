package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 歌词（SVC-02），表 music_lyric，与歌曲 1:1。 */
@Data
@TableName("music_lyric")
public class MusicLyric {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long songId;
    private String content;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
