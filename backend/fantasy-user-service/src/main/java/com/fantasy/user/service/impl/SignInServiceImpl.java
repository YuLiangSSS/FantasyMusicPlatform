package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.entity.SignInRecord;
import com.fantasy.user.mapper.SignInRecordMapper;
import com.fantasy.user.service.SignInService;
import com.fantasy.user.service.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 每日签到与星币奖励：每天固定奖励星币入钱包（REWARD 流水），连续签到天数用于展示。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SignInServiceImpl implements SignInService {

    /** 每日签到固定奖励（星币） */
    public static final long REWARD_COINS = 10;

    private final SignInRecordMapper signInRecordMapper;
    private final WalletService walletService;

    @Override
    public Map<String, Object> status(Long userId) {
        LocalDate today = LocalDate.now();
        boolean signedToday = countOf(userId, today) > 0;
        SignInRecord last = lastRecord(userId, signedToday ? today : today.minusDays(1));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("signedToday", signedToday);
        data.put("rewardCoins", REWARD_COINS);
        data.put("continuousDays", last == null ? 0 : Math.max(1, last.getContinuousDays() == null ? 1 : last.getContinuousDays()));
        data.put("totalDays", signInRecordMapper.selectCount(
                new LambdaQueryWrapper<SignInRecord>().eq(SignInRecord::getUserId, userId)));
        return data;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> signIn(Long userId) {
        LocalDate today = LocalDate.now();
        if (countOf(userId, today) > 0) {
            throw new BizException(400, "今天已经签到过啦，明天再来吧");
        }
        // 连续天数：昨天有记录则 +1，否则重新从 1 开始
        SignInRecord yesterday = lastRecord(userId, today.minusDays(1));
        int continuous = yesterday == null || yesterday.getContinuousDays() == null
                ? 1 : yesterday.getContinuousDays() + 1;

        SignInRecord record = new SignInRecord();
        record.setUserId(userId);
        record.setSignDate(today);
        record.setRewardCoins(REWARD_COINS);
        record.setContinuousDays(continuous);
        try {
            signInRecordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            // uk_user_date 唯一键兜底并发重复签到
            throw new BizException(400, "今天已经签到过啦，明天再来吧");
        }
        String bizNo = "SIGNIN-" + today;
        walletService.earn(userId, REWARD_COINS, bizNo, "每日签到奖励 " + REWARD_COINS + " 星币（连续 " + continuous + " 天）");
        log.info("[每日签到] userId={} date={} continuous={} reward={}", userId, today, continuous, REWARD_COINS);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("rewardCoins", REWARD_COINS);
        data.put("continuousDays", continuous);
        data.put("balance", walletService.balance(userId));
        return data;
    }

    private long countOf(Long userId, LocalDate date) {
        Long count = signInRecordMapper.selectCount(new LambdaQueryWrapper<SignInRecord>()
                .eq(SignInRecord::getUserId, userId)
                .eq(SignInRecord::getSignDate, date));
        return count == null ? 0 : count;
    }

    private SignInRecord lastRecord(Long userId, LocalDate date) {
        return signInRecordMapper.selectOne(new LambdaQueryWrapper<SignInRecord>()
                .eq(SignInRecord::getUserId, userId)
                .eq(SignInRecord::getSignDate, date)
                .last("limit 1"));
    }
}
