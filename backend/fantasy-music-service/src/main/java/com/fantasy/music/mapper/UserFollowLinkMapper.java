package com.fantasy.music.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 音乐人关注与账号关注的联动（同库 fantasy_music，最小 SQL）。
 *
 * <p>音乐人本质是「多了一个歌手身份的平台账号」：{@code cre_singer_info.user_id} 指向 t_user。
 * 关注这种歌手时，除了写 {@code cre_singer_follow}（歌手页粉丝数与关注状态要用），
 * 也往 {@code t_user_follow} 补一条，这样「关注歌手」和「关注这个人」是同一段关系，
 * 关注列表里不会出现同一个人的两条记录。</p>
 *
 * <p>纯曲库歌手 {@code user_id} 为空，没有账号可关注，只写 {@code cre_singer_follow}。</p>
 */
@Mapper
public interface UserFollowLinkMapper {

    /** 幂等：唯一键 uk_follow 兜住重复 */
    @Insert("INSERT IGNORE INTO t_user_follow(user_id, target_id) VALUES (#{userId}, #{targetId})")
    int link(@Param("userId") Long userId, @Param("targetId") Long targetId);

    @Delete("DELETE FROM t_user_follow WHERE user_id = #{userId} AND target_id = #{targetId}")
    int unlink(@Param("userId") Long userId, @Param("targetId") Long targetId);

    @Select("SELECT COUNT(*) FROM t_user_follow WHERE user_id = #{userId} AND target_id = #{targetId}")
    int count(@Param("userId") Long userId, @Param("targetId") Long targetId);
}
