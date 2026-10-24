package com.fantasy.user.service.impl;

import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.user.dto.SmsCodeResult;
import com.fantasy.user.service.SmsCodeService;
import com.fantasy.user.service.SmsSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

/**
 * 基于 Redis 的短信验证码实现：
 * <ul>
 *     <li>6 位数字，默认 5 分钟有效，验证通过即失效</li>
 *     <li>同一手机号 60 秒内不可重复获取</li>
 *     <li>最多允许输错 5 次，超过后必须重新获取</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmsCodeServiceImpl implements SmsCodeService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;
    private final SmsSender smsSender;

    @Value("${fantasy.sms.code-ttl-seconds:300}")
    private int codeTtlSeconds;

    @Value("${fantasy.sms.resend-seconds:60}")
    private int resendSeconds;

    @Value("${fantasy.sms.max-attempts:5}")
    private int maxAttempts;

    @Override
    public SmsCodeResult send(String phone) {
        String cooldownKey = RedisKeys.smsCooldown(phone);
        Long remain = redisTemplate.getExpire(cooldownKey, TimeUnit.SECONDS);
        if (remain != null && remain > 0) {
            throw new BizException(ErrorCode.SMS_TOO_FREQUENT,
                    "验证码已发送，请 " + remain + " 秒后再试");
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        // 先真正发送，成功后再写入 Redis / 冷却，避免发送失败还占用额度
        smsSender.send(phone, code);

        redisTemplate.opsForValue().set(RedisKeys.smsCode(phone), code, codeTtlSeconds, TimeUnit.SECONDS);
        redisTemplate.opsForValue().set(cooldownKey, "1", resendSeconds, TimeUnit.SECONDS);
        redisTemplate.delete(RedisKeys.smsAttempts(phone));

        boolean expose = smsSender.isTestPhone(phone) || smsSender.isMock();
        return new SmsCodeResult(SmsSender.mask(phone), codeTtlSeconds, resendSeconds, expose ? code : null);
    }

    @Override
    public void verify(String phone, String code) {
        String codeKey = RedisKeys.smsCode(phone);
        String cached = redisTemplate.opsForValue().get(codeKey);
        if (cached == null) {
            throw BizException.of(ErrorCode.SMS_CODE_EXPIRED);
        }

        String attemptsKey = RedisKeys.smsAttempts(phone);
        String attemptsValue = redisTemplate.opsForValue().get(attemptsKey);
        int attempts = attemptsValue == null ? 0 : Integer.parseInt(attemptsValue);
        if (attempts >= maxAttempts) {
            redisTemplate.delete(codeKey);
            redisTemplate.delete(attemptsKey);
            throw BizException.of(ErrorCode.SMS_TOO_MANY_ATTEMPTS);
        }

        if (!cached.equals(code)) {
            Long current = redisTemplate.opsForValue().increment(attemptsKey);
            if (current != null && current == 1L) {
                redisTemplate.expire(attemptsKey, codeTtlSeconds, TimeUnit.SECONDS);
            }
            int left = (int) Math.max(0, maxAttempts - (current == null ? 1 : current));
            throw new BizException(ErrorCode.SMS_CODE_INVALID,
                    left > 0 ? "验证码不正确，还可尝试 " + left + " 次" : "验证码错误次数过多，请重新获取");
        }

        redisTemplate.delete(codeKey);
        redisTemplate.delete(attemptsKey);
        redisTemplate.delete(RedisKeys.smsCooldown(phone));
    }
}
