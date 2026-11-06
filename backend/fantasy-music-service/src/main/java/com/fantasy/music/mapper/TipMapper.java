package com.fantasy.music.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.music.entity.Tip;
import org.apache.ibatis.annotations.Mapper;

/** 打赏歌手记录 Mapper（SRS SET-01） */
@Mapper
public interface TipMapper extends BaseMapper<Tip> {
}
