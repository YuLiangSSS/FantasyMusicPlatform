package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.CommentLike;
import org.apache.ibatis.annotations.Mapper;

/**
 * 评论点赞 Mapper
 */
@Mapper
public interface CommentLikeMapper extends BaseMapper<CommentLike> {
}
