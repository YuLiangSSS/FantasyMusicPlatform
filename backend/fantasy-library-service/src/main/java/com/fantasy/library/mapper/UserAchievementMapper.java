package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.UserAchievement;
import org.apache.ibatis.annotations.Mapper;

/** 用户成就 Mapper（SRS REC-04） */
@Mapper
public interface UserAchievementMapper extends BaseMapper<UserAchievement> {
}