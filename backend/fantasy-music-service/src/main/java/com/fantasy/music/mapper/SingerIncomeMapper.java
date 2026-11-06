package com.fantasy.music.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.music.entity.SingerIncome;
import org.apache.ibatis.annotations.Mapper;

/** 歌手收益账单 Mapper（SRS SET-03） */
@Mapper
public interface SingerIncomeMapper extends BaseMapper<SingerIncome> {
}
