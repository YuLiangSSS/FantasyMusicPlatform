package com.fantasy.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fantasy.user.entity.StatDaily;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 平台经营看板聚合查询（SRS ADM-01）。
 *
 * <p>所有业务表同库（fantasy_music），这里用最小粒度的聚合 SQL 取运营指标，
 * 只给管理员看板使用；金额字段 decimal 直接透传给前端展示。</p>
 */
@Mapper
public interface DashboardMapper extends BaseMapper<StatDaily> {

    /** 某天新增用户 */
    @Select("SELECT COUNT(*) FROM t_user WHERE DATE(create_time) = #{date}")
    long newUsers(@Param("date") String date);

    /** 某天活跃用户（有播放行为） */
    @Select("SELECT COUNT(DISTINCT user_id) FROM t_play_history WHERE action_type = 'PLAY' AND DATE(create_time) = #{date}")
    long activeUsers(@Param("date") String date);

    /** 某天播放次数 */
    @Select("SELECT COUNT(*) FROM t_play_history WHERE action_type = 'PLAY' AND DATE(create_time) = #{date}")
    long playCount(@Param("date") String date);

    /** 某天星币充值收入（已支付） */
    @Select("SELECT COALESCE(SUM(amount), 0) FROM t_coin_order WHERE type = 'RECHARGE' AND status = 'PAID' AND DATE(create_time) = #{date}")
    BigDecimal rechargeAmount(@Param("date") String date);

    /** 某天会员订单收入（已支付） */
    @Select("SELECT COALESCE(SUM(price), 0) FROM t_vip_order WHERE status = 'PAID' AND DATE(create_time) = #{date}")
    BigDecimal vipAmount(@Param("date") String date);

    /** 某天打赏星币总额 */
    @Select("SELECT COALESCE(SUM(coins), 0) FROM t_tip WHERE DATE(create_time) = #{date}")
    long tipCoins(@Param("date") String date);

    /** 某天收费单曲成交笔数 */
    @Select("SELECT COUNT(*) FROM t_song_purchase WHERE DATE(create_time) = #{date}")
    long purchaseCount(@Param("date") String date);

    // ---------------------------------------------------------------- 收入构成（SRS ADM-01）

    /** 区间内会员订单收入（元，已支付） */
    @Select("SELECT COALESCE(SUM(price), 0) FROM t_vip_order WHERE status = 'PAID' AND create_time >= #{from}")
    BigDecimal revenueVip(@Param("from") String from);

    /** 区间内星币充值收入（元，已支付） */
    @Select("SELECT COALESCE(SUM(amount), 0) FROM t_coin_order WHERE type = 'RECHARGE' AND status = 'PAID' AND create_time >= #{from}")
    BigDecimal revenueRecharge(@Param("from") String from);

    /** 区间内打赏星币总额（按 100 星币 = 1 元折算） */
    @Select("SELECT COALESCE(SUM(coins), 0) FROM t_tip WHERE create_time >= #{from}")
    long revenueTipCoins(@Param("from") String from);

    /** 区间内收费单曲成交星币总额（按 100 星币 = 1 元折算） */
    @Select("SELECT COALESCE(SUM(price_coin), 0) FROM t_song_purchase WHERE create_time >= #{from}")
    long revenuePurchaseCoins(@Param("from") String from);

    /** 区间内广告有效播放次数（满 15 秒，每条有效播放按 0.1 元广告收入计） */
    @Select("SELECT COUNT(*) FROM t_ad_play_record WHERE counted = 1 AND create_time >= #{from}")
    long revenueAdPlays(@Param("from") String from);

    // ---------------------------------------------------------------- 播放质量（有效播放 / 完播率）

    /** 区间内播放次数 */
    @Select("SELECT COUNT(*) FROM t_play_history WHERE action_type = 'PLAY' AND create_time >= #{from}")
    long playCountSince(@Param("from") String from);

    /** 区间内有效播放（播放时长 ≥ 30 秒） */
    @Select("SELECT COUNT(*) FROM t_play_history WHERE action_type = 'PLAY' AND play_duration >= 30 AND create_time >= #{from}")
    long effectivePlayCountSince(@Param("from") String from);

    /** 区间内完播次数 */
    @Select("SELECT COUNT(*) FROM t_play_history WHERE action_type = 'PLAY' AND is_completed = 1 AND create_time >= #{from}")
    long completedPlayCountSince(@Param("from") String from);

    /** 区间内按天的播放 / 有效播放 / 完播 */
    @Select("SELECT DATE(create_time) AS day, COUNT(*) AS plays, "
            + "SUM(CASE WHEN play_duration >= 30 THEN 1 ELSE 0 END) AS effectivePlays, "
            + "SUM(CASE WHEN is_completed = 1 THEN 1 ELSE 0 END) AS completedPlays "
            + "FROM t_play_history WHERE action_type = 'PLAY' AND create_time >= #{from} "
            + "GROUP BY DATE(create_time) ORDER BY day")
    List<Map<String, Object>> playQualityDaily(@Param("from") String from);

    // ---------------------------------------------------------------- 累计口径

    @Select("SELECT COUNT(*) FROM t_user")
    long totalUsers();

    @Select("SELECT COUNT(*) FROM t_user WHERE vip_expire_time IS NOT NULL AND vip_expire_time > NOW()")
    long activeVipUsers();

    @Select("SELECT COUNT(*) FROM t_play_history WHERE action_type = 'PLAY'")
    long totalPlays();

    @Select("SELECT COALESCE(SUM(amount), 0) FROM t_coin_order WHERE type = 'RECHARGE' AND status = 'PAID'")
    BigDecimal totalRechargeAmount();

    @Select("SELECT COALESCE(SUM(price), 0) FROM t_vip_order WHERE status = 'PAID'")
    BigDecimal totalVipAmount();

    @Select("SELECT COALESCE(SUM(coins), 0) FROM t_tip")
    long totalTipCoins();

    @Select("SELECT COUNT(*) FROM t_song_purchase")
    long totalPurchaseCount();

    // ---------------------------------------------------------------- 内容与待办

    @Select("SELECT COUNT(*) FROM music_song WHERE publish_status = 'PUBLISHED'")
    long publishedSongs();

    @Select("SELECT COUNT(*) FROM music_song WHERE review_status = 'PENDING'")
    long pendingAuditSongs();

    @Select("SELECT COUNT(*) FROM cre_singer_info")
    long totalSingers();

    @Select("SELECT COUNT(*) FROM t_report WHERE status = 'PENDING'")
    long pendingReports();

    @Select("SELECT COUNT(*) FROM t_appeal WHERE status = 'PENDING'")
    long pendingAppeals();

    @Select("SELECT COUNT(*) FROM t_promotion_apply WHERE status = 'PENDING'")
    long pendingPromotions();

    @Select("SELECT COUNT(*) FROM t_withdraw_apply WHERE status = 'PENDING'")
    long pendingWithdrawals();

    /** 近 N 天播放 Top 歌曲（带歌名与歌手名） */
    @Select("SELECT h.song_id AS songId, s.title AS title, s.artist_name AS artistName, COUNT(*) AS playCount "
            + "FROM t_play_history h LEFT JOIN music_song s ON s.id = h.song_id "
            + "WHERE h.action_type = 'PLAY' AND h.create_time >= DATE_SUB(NOW(), INTERVAL #{days} DAY) "
            + "GROUP BY h.song_id, s.title, s.artist_name ORDER BY playCount DESC LIMIT #{limit}")
    List<Map<String, Object>> topSongs(@Param("days") int days, @Param("limit") int limit);
}
