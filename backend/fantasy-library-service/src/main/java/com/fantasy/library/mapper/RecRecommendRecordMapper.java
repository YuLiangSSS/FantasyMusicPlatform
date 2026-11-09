package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.RecRecommendRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface RecRecommendRecordMapper extends BaseMapper<RecRecommendRecord> {

    /** 推荐效果：按歌曲聚合曝光/点击（SVC-10 效果回写统计） */
    @Select("SELECT song_id AS songId, COUNT(*) AS exposure, SUM(clicked) AS clicks "
            + "FROM rec_recommend_record WHERE create_time >= #{since} "
            + "GROUP BY song_id ORDER BY exposure DESC LIMIT #{limit}")
    List<Map<String, Object>> statsBySong(@Param("since") LocalDateTime since, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM rec_recommend_record WHERE create_time >= #{since}")
    long countSince(@Param("since") LocalDateTime since);

    @Select("SELECT COUNT(*) FROM rec_recommend_record WHERE create_time >= #{since} AND clicked = 1")
    long clickedSince(@Param("since") LocalDateTime since);
}
