package com.fantasy.user.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 歌手关注相关的统计（同库 fantasy_music，只读，供社交页数字使用）。
 *
 * <p>用户关注落在 {@code t_user_follow}，关注歌手落在 {@code cre_singer_follow}。
 * 音乐人账号会同时出现在两边，所以「关注总数」要减去重复计算的部分，
 * 否则同一个人会被数两次。</p>
 */
@Mapper
public interface SingerFollowStatMapper {

    /** 某人关注了多少位歌手（含纯曲库歌手） */
    @Select("SELECT COUNT(*) FROM cre_singer_follow WHERE user_id = #{userId}")
    int followedArtistCount(@Param("userId") Long userId);

    /**
     * 已关注的歌手里，同一个人又以账号形式被关注的条数。
     *
     * <p>条件：歌手指向了一个平台账号（{@code cre_singer_info.user_id} 非空），
     * 且这个用户也关注了那个账号。这部分在「关注人 + 关注歌手」里被算了两次。</p>
     */
    @Select("SELECT COUNT(*) FROM cre_singer_follow f "
            + "JOIN cre_singer_info s ON s.id = f.singer_id "
            + "WHERE f.user_id = #{userId} AND s.user_id IS NOT NULL "
            + "AND EXISTS (SELECT 1 FROM t_user_follow u "
            + "            WHERE u.user_id = #{userId} AND u.target_id = s.user_id)")
    int followedArtistOverlap(@Param("userId") Long userId);
}
