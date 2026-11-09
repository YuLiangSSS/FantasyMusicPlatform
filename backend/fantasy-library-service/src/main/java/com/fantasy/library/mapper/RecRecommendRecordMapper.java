package com.fantasy.library.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.library.entity.RecRecommendRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 推荐曝光/点击记录。
 *
 * <p>统计口径：只算「真实曝光行」（position >= 0）。
 * 用户没有走推荐、直接点播时补插的记录用 position = -1 标记，
 * 不参与曝光/CTR 计算，避免把 CTR 算虚高。</p>
 */
@Mapper
public interface RecRecommendRecordMapper extends BaseMapper<RecRecommendRecord> {

    @Select("SELECT song_id AS songId, COUNT(*) AS exposure, SUM(clicked) AS clicks "
            + "FROM rec_recommend_record WHERE create_time >= #{since} AND position >= 0 "
            + "GROUP BY song_id ORDER BY exposure DESC LIMIT #{limit}")
    List<Map<String, Object>> statsBySong(@Param("since") LocalDateTime since, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM rec_recommend_record WHERE create_time >= #{since} AND position >= 0")
    long countSince(@Param("since") LocalDateTime since);

    @Select("SELECT COUNT(*) FROM rec_recommend_record "
            + "WHERE create_time >= #{since} AND position >= 0 AND clicked = 1")
    long clickedSince(@Param("since") LocalDateTime since);

    /** 未经过推荐的直接点播次数（不参与 CTR，但可以看"推荐外消费"） */
    @Select("SELECT COUNT(*) FROM rec_recommend_record WHERE create_time >= #{since} AND position < 0")
    long directClickSince(@Param("since") LocalDateTime since);
}
