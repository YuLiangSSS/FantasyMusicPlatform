package com.fantasy.music.mapper;

import com.fantasy.music.dto.SingerPlayStat;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.List;

/**
 * 收益分成结算用的跨表统计（SRS SET-03）。
 *
 * <p>会员费、广告收入与收听占比都来自同库的订单 / 播放 / 广告观看记录，
 * 这里用只读 SQL 聚合，避免为了结算再复制一套实体。</p>
 */
@Mapper
public interface ShareStatMapper {

    /** 当月会员订单收入（元）：已支付订单按支付时间（缺省取创建时间）归月 */
    @Select("""
            SELECT COALESCE(SUM(price), 0)
            FROM t_vip_order
            WHERE status = 'PAID'
              AND DATE_FORMAT(COALESCE(pay_time, create_time), '%Y-%m') = #{month}
            """)
    BigDecimal memberRevenueYuan(@Param("month") String month);

    /** 当月广告有效播放次数（满 15 秒，每条按 0.1 元 = 10 星币广告收入计） */
    @Select("""
            SELECT COUNT(*)
            FROM t_ad_play_record
            WHERE counted = 1 AND DATE_FORMAT(create_time, '%Y-%m') = #{month}
            """)
    long adViewCount(@Param("month") String month);

    /**
     * 当月「会员收听」分布：只统计当月有已支付会员订单的用户产生的播放，
     * 按歌曲归属歌手聚合，用于会员费按收听占比平分。
     */
    @Select("""
            SELECT m.artist_id AS singerId, COUNT(*) AS plays
            FROM t_play_history p
            JOIN music_song m ON m.id = p.song_id
            WHERE p.action_type = 'PLAY'
              AND m.artist_id IS NOT NULL
              AND DATE_FORMAT(p.create_time, '%Y-%m') = #{month}
              AND EXISTS (
                  SELECT 1 FROM t_vip_order o
                  WHERE o.user_id = p.user_id
                    AND o.status = 'PAID'
                    AND DATE_FORMAT(COALESCE(o.pay_time, o.create_time), '%Y-%m') = #{month}
              )
            GROUP BY m.artist_id
            """)
    List<SingerPlayStat> memberPlaysBySinger(@Param("month") String month);

    /** 当月全站播放分布（按歌手），用于广告收入分成 */
    @Select("""
            SELECT m.artist_id AS singerId, COUNT(*) AS plays
            FROM t_play_history p
            JOIN music_song m ON m.id = p.song_id
            WHERE p.action_type = 'PLAY'
              AND m.artist_id IS NOT NULL
              AND DATE_FORMAT(p.create_time, '%Y-%m') = #{month}
            GROUP BY m.artist_id
            """)
    List<SingerPlayStat> playsBySinger(@Param("month") String month);
}
