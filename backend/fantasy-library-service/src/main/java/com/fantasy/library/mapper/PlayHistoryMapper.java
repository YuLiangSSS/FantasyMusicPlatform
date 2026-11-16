package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.library.entity.PlayHistory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface PlayHistoryMapper extends BaseMapper<PlayHistory> {

    /** 最近播放的歌曲ID（按最近播放时间去重） */
    @Select("SELECT song_id FROM t_play_history WHERE user_id = #{userId} AND action_type = 'PLAY' "
            + "GROUP BY song_id ORDER BY MAX(create_time) DESC LIMIT #{limit}")
    List<Long> recentSongIds(@Param("userId") Long userId, @Param("limit") int limit);

    /** 行为窗口内播放过的歌曲ID（去重，用于「猜你喜欢」过滤已听） */
    @Select("SELECT DISTINCT song_id FROM t_play_history WHERE user_id = #{userId} AND action_type = 'PLAY' "
            + "AND create_time >= DATE_SUB(NOW(), INTERVAL #{days} DAY)")
    List<Long> playedSongIds(@Param("userId") Long userId, @Param("days") int days);

    /** 行为窗口内播放次数最多的歌曲ID */
    @Select("SELECT song_id FROM t_play_history WHERE user_id = #{userId} AND action_type = 'PLAY' "
            + "AND create_time >= DATE_SUB(NOW(), INTERVAL #{days} DAY) "
            + "GROUP BY song_id ORDER BY COUNT(*) DESC LIMIT #{limit}")
    List<Long> topPlayedSongIds(@Param("userId") Long userId,
                                @Param("days") int days,
                                @Param("limit") int limit);
}
