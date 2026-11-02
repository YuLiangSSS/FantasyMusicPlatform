package com.fantasy.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.user.entity.SocialMessage;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface SocialMessageMapper extends BaseMapper<SocialMessage> {

    /** 会话里最后一条消息（任意方向），用于判断「对方是否已回复」 */
    @Select("SELECT * FROM t_social_message " +
            "WHERE (from_id = #{a} AND to_id = #{b}) OR (from_id = #{b} AND to_id = #{a}) " +
            "ORDER BY id DESC LIMIT 1")
    SocialMessage lastMessage(@Param("a") Long a, @Param("b") Long b);

    /** 把对方发给我的消息标记为已读 */
    @Update("UPDATE t_social_message SET read_flag = 1 WHERE from_id = #{peerId} AND to_id = #{userId} AND read_flag = 0")
    int markRead(@Param("userId") Long userId, @Param("peerId") Long peerId);

    /** 未读总数 */
    @Select("SELECT COUNT(*) FROM t_social_message WHERE to_id = #{userId} AND read_flag = 0")
    int countUnread(@Param("userId") Long userId);
}
