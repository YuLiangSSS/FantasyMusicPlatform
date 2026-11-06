package com.fantasy.music.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.music.entity.Moment;
import org.apache.ibatis.annotations.Mapper;

/** 歌手动态 Mapper（SRS CRE-05） */
@Mapper
public interface MomentMapper extends BaseMapper<Moment> {
}
