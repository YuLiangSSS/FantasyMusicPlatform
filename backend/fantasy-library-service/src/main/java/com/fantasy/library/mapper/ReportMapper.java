package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.Report;
import org.apache.ibatis.annotations.Mapper;

/** 内容举报工单 Mapper（SRS SOC-05 / ADM-06） */
@Mapper
public interface ReportMapper extends BaseMapper<Report> {
}
