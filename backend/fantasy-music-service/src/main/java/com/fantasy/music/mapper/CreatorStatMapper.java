package com.fantasy.music.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 创作者数据看板统计（SRS CRE-01）：按歌手统计区间播放、有效播放、完播与粉丝数。
 */
@Mapper
public interface CreatorStatMapper {

    @Select("SELECT COUNT(*) FROM cre_singer_follow WHERE singer_id = #{singerId}")
    long followerCount(@Param("singerId") Long singerId);

    @Select("SELECT COUNT(*) FROM t_play_history p JOIN music_song m ON m.id = p.song_id "
            + "WHERE m.artist_id = #{singerId} AND p.action_type = 'PLAY' AND p.create_time >= #{from}")
    long playsSince(@Param("singerId") Long singerId, @Param("from") String from);

    @Select("SELECT COUNT(*) FROM t_play_history p JOIN music_song m ON m.id = p.song_id "
            + "WHERE m.artist_id = #{singerId} AND p.action_type = 'PLAY' AND p.play_duration >= 30 AND p.create_time >= #{from}")
    long effectiveSince(@Param("singerId") Long singerId, @Param("from") String from);

    @Select("SELECT COUNT(*) FROM t_play_history p JOIN music_song m ON m.id = p.song_id "
            + "WHERE m.artist_id = #{singerId} AND p.action_type = 'PLAY' AND p.is_completed = 1 AND p.create_time >= #{from}")
    long completedSince(@Param("singerId") Long singerId, @Param("from") String from);
}
