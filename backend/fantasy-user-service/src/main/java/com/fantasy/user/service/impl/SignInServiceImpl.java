package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.entity.SignInRecord;
import com.fantasy.user.mapper.SignInRecordMapper;
import com.fantasy.user.service.RewardAccountService;
import com.fantasy.user.service.SignInService;
import com.fantasy.user.service.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 每日签到与星币奖励。
 *
 * <p>规则（SRS 2.12 UC-MSG-02 的连续签到达标奖励 + 每日基础反馈）：</p>
 * <ul>
 *     <li>每人每天只能签到一次，唯一键 {@code uk_user_date} 兜底并发重复签到；</li>
 *     <li>每天签到发放基础奖励 {@link #BASE_REWARD_COINS} 星币；</li>
 *     <li>连续签到天数每满 {@link #MILESTONE_INTERVAL} 天（5、10、15…），当天额外发放
 *         {@link #MILESTONE_REWARD_COINS} 星币里程碑奖励；</li>
 *     <li>奖励通过钱包 {@code earn} 记 REWARD 流水，流水号同时写入签到记录便于对账；</li>
 *     <li>不支持补签，连续天数只由「昨天是否有签到」决定。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SignInServiceImpl implements SignInService {

    /** 每日基础奖励（星币） */
    public static final long BASE_REWARD_COINS = 5;

    /** 连续签到里程碑额外奖励（星币） */
    public static final long MILESTONE_REWARD_COINS = 10;

    /** 里程碑间隔天数：连续天数为其整数倍时发里程碑奖励 */
    public static final int MILESTONE_INTERVAL = 5;

    private final SignInRecordMapper signInRecordMapper;
    private final WalletService walletService;
    private final RewardAccountService rewardAccountService;

    @Override
    public Map<String, Object> status(Long userId) {
        LocalDate today = LocalDate.now();
        SignInRecord todayRecord = recordOf(userId, today);
        boolean signedToday = todayRecord != null;
        SignInRecord last = signedToday ? todayRecord : recordOf(userId, today.minusDays(1));
        int continuous = continuousOf(last);
        int todayContinuous = signedToday ? continuous : continuous + 1;

        long base = BASE_REWARD_COINS;
        long bonus = isMilestone(todayContinuous) ? MILESTONE_REWARD_COINS : 0;
        long reward = signedToday ? Math.max(0L, coinsOf(todayRecord)) : base + bonus;

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("signedToday", signedToday);
        data.put("rewardCoins", reward);
        data.put("baseRewardCoins", base);
        data.put("bonusCoins", signedToday ? Math.max(0L, reward - base) : bonus);
        data.put("continuousDays", continuous);
        data.put("todayContinuousDays", todayContinuous);
        data.put("totalDays", totalDays(userId));
        data.put("balance", rewardAccountService.balance(userId));
        data.put("rewardBalance", rewardAccountService.balance(userId));
        data.put("walletBalance", walletService.balance(userId));
        data.put("milestoneInterval", MILESTONE_INTERVAL);
        data.put("milestoneRewardCoins", MILESTONE_REWARD_COINS);
        data.put("daysToMilestone", daysToMilestone(todayContinuous, signedToday));
        data.put("signCalendar", calendarOf(userId, YearMonth.from(today)));
        return data;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> signIn(Long userId, String ip) {
        LocalDate today = LocalDate.now();
        if (recordOf(userId, today) != null) {
            throw new BizException(400, "今天已经签到过啦，明天再来吧");
        }
        // 连续天数：昨天有记录则 +1，否则重新从 1 开始
        int continuous = continuousOf(recordOf(userId, today.minusDays(1))) + 1;
        long base = BASE_REWARD_COINS;
        long bonus = isMilestone(continuous) ? MILESTONE_REWARD_COINS : 0;
        long reward = base + bonus;
        String transNo = reward > 0 ? transNo(userId, today) : null;

        SignInRecord record = new SignInRecord();
        record.setUserId(userId);
        record.setSignDate(today);
        record.setRewardCoins(reward);
        record.setContinuousDays(continuous);
        record.setSignIp(ip);
        record.setRewardTransNo(transNo);
        try {
            signInRecordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            // uk_user_date 唯一键兜底并发重复签到
            throw new BizException(400, "今天已经签到过啦，明天再来吧");
        }
        if (reward > 0) {
            String remark = bonus > 0
                    ? "每日签到：连续 " + continuous + " 天，基础 " + base + " + 连续奖励 " + bonus + " 星币"
                    : "每日签到：连续 " + continuous + " 天，奖励 " + base + " 星币";
            rewardAccountService.earn(userId, reward, transNo, remark);
        }
        log.info("[每日签到] userId={} date={} continuous={} reward={} bonus={} transNo={} ip={}",
                userId, today, continuous, reward, bonus, transNo, ip);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("signedToday", true);
        data.put("rewardCoins", reward);
        data.put("baseRewardCoins", base);
        data.put("bonusCoins", bonus);
        data.put("continuousDays", continuous);
        data.put("todayContinuousDays", continuous);
        data.put("totalDays", totalDays(userId));
        data.put("balance", rewardAccountService.balance(userId));
        data.put("rewardBalance", rewardAccountService.balance(userId));
        data.put("walletBalance", walletService.balance(userId));
        data.put("milestoneInterval", MILESTONE_INTERVAL);
        data.put("milestoneRewardCoins", MILESTONE_REWARD_COINS);
        data.put("daysToMilestone", daysToMilestone(continuous, true));
        data.put("signCalendar", calendarOf(userId, YearMonth.from(today)));
        return data;
    }

    @Override
    public Map<String, Object> records(Long userId, Integer year, Integer month) {
        YearMonth target = resolveMonth(year, month);
        List<SignInRecord> list = monthRecords(userId, target);
        List<Map<String, Object>> items = new ArrayList<>(list.size());
        for (SignInRecord record : list) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("signDate", record.getSignDate() == null ? null : record.getSignDate().toString());
            item.put("rewardCoins", coinsOf(record));
            item.put("continuousDays", record.getContinuousDays() == null ? 1 : record.getContinuousDays());
            items.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("year", target.getYear());
        data.put("month", target.getMonthValue());
        data.put("records", items);
        data.put("monthDays", items.size());
        data.put("totalDays", totalDays(userId));
        return data;
    }

    /* ------------------------------------------------------------------ */

    private YearMonth resolveMonth(Integer year, Integer month) {
        if (year == null && month == null) {
            return YearMonth.now();
        }
        if (year == null || month == null) {
            throw new BizException(400, "查询签到记录需要同时提供年份和月份");
        }
        if (year < 2000 || year > 2100 || month < 1 || month > 12) {
            throw new BizException(400, "查询的签到月份不合法");
        }
        return YearMonth.of(year, month);
    }

    private List<SignInRecord> monthRecords(Long userId, YearMonth month) {
        return signInRecordMapper.selectList(new LambdaQueryWrapper<SignInRecord>()
                .eq(SignInRecord::getUserId, userId)
                .ge(SignInRecord::getSignDate, month.atDay(1))
                .le(SignInRecord::getSignDate, month.atEndOfMonth())
                .orderByDesc(SignInRecord::getSignDate));
    }

    /** 签到日历：本月已签日期 + 今天，前端直接渲染月历 */
    private Map<String, Object> calendarOf(Long userId, YearMonth month) {
        LocalDate today = LocalDate.now();
        List<Integer> signedDays = new ArrayList<>();
        for (SignInRecord record : monthRecords(userId, month)) {
            if (record.getSignDate() != null) {
                signedDays.add(record.getSignDate().getDayOfMonth());
            }
        }
        signedDays.sort(Integer::compareTo);
        Map<String, Object> calendar = new LinkedHashMap<>();
        calendar.put("year", month.getYear());
        calendar.put("month", month.getMonthValue());
        calendar.put("signedDays", signedDays);
        calendar.put("signedCount", signedDays.size());
        calendar.put("today", YearMonth.from(today).equals(month) ? today.getDayOfMonth() : null);
        return calendar;
    }

    private long totalDays(Long userId) {
        Long count = signInRecordMapper.selectCount(
                new LambdaQueryWrapper<SignInRecord>().eq(SignInRecord::getUserId, userId));
        return count == null ? 0L : count;
    }

    private SignInRecord recordOf(Long userId, LocalDate date) {
        return signInRecordMapper.selectOne(new LambdaQueryWrapper<SignInRecord>()
                .eq(SignInRecord::getUserId, userId)
                .eq(SignInRecord::getSignDate, date)
                .last("limit 1"));
    }

    private static int continuousOf(SignInRecord record) {
        if (record == null || record.getContinuousDays() == null) {
            return 0;
        }
        return Math.max(1, record.getContinuousDays());
    }

    private static long coinsOf(SignInRecord record) {
        return record == null || record.getRewardCoins() == null ? 0L : record.getRewardCoins();
    }

    private static boolean isMilestone(int continuousDays) {
        return continuousDays > 0 && continuousDays % MILESTONE_INTERVAL == 0;
    }

    /**
     * 还需要连续签到几天才能拿到下一次里程碑奖励（今天算不算已签由 signedToday 决定）：
     * 今天签完正好达标且今天还没签 → 0（今天签到即可领）；今天已签达标 → 间隔天数。
     */
    private static int daysToMilestone(int continuousDays, boolean signedToday) {
        int rest = continuousDays % MILESTONE_INTERVAL;
        if (rest != 0) {
            return MILESTONE_INTERVAL - rest;
        }
        return signedToday ? MILESTONE_INTERVAL : 0;
    }

    /** 每个用户每天一条奖励流水号，便于和 t_wallet_tx.biz_no 对账 */
    private static String transNo(Long userId, LocalDate date) {
        return "SIGNIN-" + date + "-" + userId;
    }
}
