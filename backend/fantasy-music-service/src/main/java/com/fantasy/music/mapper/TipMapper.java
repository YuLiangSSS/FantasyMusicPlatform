package com.fantasy.music.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.music.entity.Tip;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 打赏歌手记录 Mapper（SRS SET-01） */
@Mapper
public interface TipMapper extends BaseMapper<Tip> {

    /** 打赏人展示名：优先昵称，兜底用户名（送礼播报用） */
    @Select("SELECT COALESCE(NULLIF(nickname, ''), username) FROM t_user WHERE id = #{userId}")
    String userName(@Param("userId") Long userId);
}
