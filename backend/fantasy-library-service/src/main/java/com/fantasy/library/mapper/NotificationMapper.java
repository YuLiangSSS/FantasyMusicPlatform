package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.Notification;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface NotificationMapper extends BaseMapper<Notification> {

    /** 按分类统计未读数（is_read = 0） */
    @Select("""
            SELECT category, COUNT(*) AS cnt
            FROM t_notification
            WHERE receiver_id = #{receiverId} AND is_read = 0 AND is_deleted = 0
              AND category IN ('interact', 'system')
            GROUP BY category
            """)
    List<Map<String, Object>> countUnreadGroupByCategory(@Param("receiverId") Long receiverId);
}
