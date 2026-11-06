package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.SensitiveWord;
import org.apache.ibatis.annotations.Mapper;

/** 敏感词库 Mapper（SRS BR-08） */
@Mapper
public interface SensitiveWordMapper extends BaseMapper<SensitiveWord> {
}