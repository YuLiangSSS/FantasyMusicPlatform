package com.fantasy.music.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.music.entity.AdPlayRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 广告播放记录（SRS ADM-05，满 15 秒才计有效播放） */
@Mapper
public interface AdPlayRecordMapper extends BaseMapper<AdPlayRecord> {

    @Select("SELECT COUNT(*) FROM t_ad_play_record WHERE ad_id = #{adId} AND counted = 1")
    long countedPlays(@Param("adId") Long adId);

    @Select("SELECT COUNT(*) FROM t_ad_play_record WHERE ad_id = #{adId}")
    long attempts(@Param("adId") Long adId);

    @Select("SELECT COALESCE(AVG(watched_seconds), 0) FROM t_ad_play_record WHERE ad_id = #{adId} AND counted = 1")
    double avgWatchedSeconds(@Param("adId") Long adId);
}
