package com.fantasy.user.service;

import java.util.Map;

/**
 * 每日签到与星币奖励（SVC-11）
 */
public interface SignInService {

    /**
     * 签到状态：{ signedToday, rewardCoins, continuousDays, totalDays }
     * <p>continuousDays 在今日已签时为今天的连续天数，否则为「若今天签到的连续天数」。</p>
     */
    Map<String, Object> status(Long userId);

    /** 今日签到：成功返回 { rewardCoins, continuousDays, balance }，重复签到报错 */
    Map<String, Object> signIn(Long userId);
}
