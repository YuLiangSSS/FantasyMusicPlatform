package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.SensitiveHit;
import org.apache.ibatis.annotations.Mapper;

/** 敏感词命中留痕 Mapper（SRS BR-08） */
@Mapper
public interface SensitiveHitMapper extends BaseMapper<SensitiveHit> {
}