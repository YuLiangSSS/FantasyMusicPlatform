package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.PlayHistory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PlayHistoryMapper extends BaseMapper<PlayHistory> {

    /** 最近播放的歌曲ID（按最近播放时间去重） */
    @Select("SELECT song_id FROM t_play_history WHERE user_id = #{userId} AND action_type = 'PLAY' "
            + "GROUP BY song_id ORDER BY MAX(create_time) DESC LIMIT #{limit}")
    List<Long> recentSongIds(@Param("userId") Long userId, @Param("limit") int limit);
}
