package com.fantasy.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.user.entity.SocialSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SocialSessionMapper extends BaseMapper<SocialSession> {

    /** 未读数总和（用于好友页角标） */
    @Select("SELECT COALESCE(SUM(unread), 0) FROM t_social_session WHERE user_id = #{userId}")
    int sumUnread(@Param("userId") Long userId);

    /** 会话列表：置顶优先，再按最后消息时间倒序 */
    @Select("SELECT * FROM t_social_session WHERE user_id = #{userId} "
            + "ORDER BY pinned DESC, last_time DESC, id DESC LIMIT #{limit}")
    List<SocialSession> listSessions(@Param("userId") Long userId, @Param("limit") int limit);
}
