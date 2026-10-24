package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.Comment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * 歌曲评论 Mapper
 */
@Mapper
public interface CommentMapper extends BaseMapper<Comment> {

    /**
     * 热门讨论歌曲：按评论数（含楼中楼回复）倒序，评论数相同按最近评论时间倒序。
     * <p>返回列使用驼峰别名，避免依赖 map-underscore-to-camel-case 对 Map 结果的处理。</p>
     */
    @Select("""
            SELECT song_id AS songId, COUNT(*) AS commentCount
            FROM t_comment
            GROUP BY song_id
            ORDER BY commentCount DESC, MAX(create_time) DESC
            LIMIT #{limit}
            """)
    List<Map<String, Object>> selectHotSongs(@Param("limit") int limit);

    /** 点赞数 +1（列自增，避免「读-改-写」并发覆盖） */
    @Update("UPDATE t_comment SET like_count = like_count + 1 WHERE id = #{id}")
    int increaseLikeCount(@Param("id") Long id);

    /** 点赞数 -1（下限 0，兜底脏数据） */
    @Update("UPDATE t_comment SET like_count = GREATEST(like_count - 1, 0) WHERE id = #{id}")
    int decreaseLikeCount(@Param("id") Long id);
}
