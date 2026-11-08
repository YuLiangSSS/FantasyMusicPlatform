package com.fantasy.user.service;

import java.util.Map;

/**
 * 每日签到与星币奖励（SRS 2.12 UC-MSG-02 / SVC-11）
 */
public interface SignInService {

    /**
     * 签到状态（签到日历 + 奖励预告）：
     * { signedToday, rewardCoins, baseRewardCoins, bonusCoins, continuousDays, todayContinuousDays,
     *   totalDays, balance, milestoneInterval, milestoneRewardCoins, daysToMilestone, signCalendar }
     * <p>continuousDays 在今日已签时为截至今天的连续天数，否则为截至昨天的连续天数；
     * todayContinuousDays 表示「今天签到后的连续天数」。</p>
     */
    Map<String, Object> status(Long userId);

    /**
     * 今日签到：成功返回 { signedToday, rewardCoins, baseRewardCoins, bonusCoins, continuousDays,
     * totalDays, balance, milestoneInterval, milestoneRewardCoins, daysToMilestone, signCalendar }，
     * 已签到过报 400。
     *
     * @param ip 客户端 IP，用于风控留痕，可为 null
     */
    Map<String, Object> signIn(Long userId, String ip);

    /**
     * 月度签到记录：{ year, month, records: [{ signDate, rewardCoins, continuousDays }], totalDays }
     * <p>不传年月时返回当前月。</p>
     */
    Map<String, Object> records(Long userId, Integer year, Integer month);
}
