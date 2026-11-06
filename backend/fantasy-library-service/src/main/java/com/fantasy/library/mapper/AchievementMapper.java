package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.Achievement;
import org.apache.ibatis.annotations.Mapper;

/** 成就定义 Mapper（SRS REC-04） */
@Mapper
public interface AchievementMapper extends BaseMapper<Achievement> {
}