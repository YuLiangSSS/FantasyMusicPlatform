package com.fantasy.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.user.entity.UserFollow;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface UserFollowMapper extends BaseMapper<UserFollow> {

    /** 是否关注 */
    @Select("SELECT COUNT(*) FROM t_user_follow WHERE user_id = #{userId} AND target_id = #{targetId}")
    int countFollow(@Param("userId") Long userId, @Param("targetId") Long targetId);

    /** 是否互关（好友） */
    @Select("SELECT COUNT(*) FROM t_user_follow a JOIN t_user_follow b " +
            "ON a.user_id = b.target_id AND a.target_id = b.user_id " +
            "WHERE a.user_id = #{userId} AND a.target_id = #{targetId}")
    int countMutual(@Param("userId") Long userId, @Param("targetId") Long targetId);

    @Delete("DELETE FROM t_user_follow WHERE user_id = #{userId} AND target_id = #{targetId}")
    int deleteFollow(@Param("userId") Long userId, @Param("targetId") Long targetId);

    /** 好友数（互相关注的对数） */
    @Select("SELECT COUNT(*) FROM t_user_follow a JOIN t_user_follow b " +
            "ON a.target_id = b.user_id AND a.user_id = b.target_id " +
            "WHERE a.user_id = #{userId}")
    int countFriends(@Param("userId") Long userId);
}
