package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 歌曲标签（SVC-02），表 music_song_tag，一首歌多个标签。 */
@Data
@TableName("music_song_tag")
public class MusicSongTag {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long songId;
    private String tagName;
    private LocalDateTime createTime;
}
