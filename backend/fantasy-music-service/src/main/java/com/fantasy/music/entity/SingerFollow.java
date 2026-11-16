package com.fantasy.music.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 歌手关注关系：用户关注音乐人，表 cre_singer_follow。
 *
 * <p>独立于用户之间的 {@code t_user_follow}：歌手可以是纯曲库歌手（{@code cre_singer_info.user_id}
 * 为 null，没有对应平台账号），用用户关注表存不了，所以按 singerId 单独记一份。</p>
 */
@Data
@TableName("cre_singer_follow")
public class SingerFollow {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关注人（t_user.id） */
    private Long userId;

    /** 被关注歌手（cre_singer_info.id） */
    private Long singerId;

    private LocalDateTime createTime;
}
