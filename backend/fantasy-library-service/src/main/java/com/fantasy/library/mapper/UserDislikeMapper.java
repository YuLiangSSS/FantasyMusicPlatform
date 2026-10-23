package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.UserDislike;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface UserDislikeMapper extends BaseMapper<UserDislike> {

    @Select("SELECT song_id FROM t_user_dislike WHERE user_id = #{userId}")
    List<Long> songIds(@Param("userId") Long userId);

    /**
     * 最近 N 天内被频繁点「不感兴趣」的歌手（用于推荐降权）
     * 同一歌手被点次数达到阈值，即认为用户不喜欢该歌手，暂时屏蔽其歌曲。
     */
    @Select("SELECT artist_id FROM t_user_dislike WHERE user_id = #{userId} AND artist_id IS NOT NULL "
            + "AND create_time >= DATE_SUB(NOW(), INTERVAL #{days} DAY) "
            + "GROUP BY artist_id HAVING COUNT(*) >= #{threshold}")
    List<Long> mutedArtistIds(@Param("userId") Long userId,
                              @Param("days") int days,
                              @Param("threshold") int threshold);
}
