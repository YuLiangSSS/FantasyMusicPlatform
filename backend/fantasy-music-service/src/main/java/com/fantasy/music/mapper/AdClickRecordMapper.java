package com.fantasy.music.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.music.entity.AdClickRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 广告点击记录（SRS ADM-05） */
@Mapper
public interface AdClickRecordMapper extends BaseMapper<AdClickRecord> {

    @Select("SELECT COUNT(*) FROM t_ad_click_record WHERE ad_id = #{adId}")
    long clicks(@Param("adId") Long adId);
}
