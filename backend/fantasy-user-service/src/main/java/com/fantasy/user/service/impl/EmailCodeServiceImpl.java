package com.fantasy.user.service.impl;

import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.user.dto.EmailCodeResult;
import com.fantasy.user.service.EmailCodeService;
import com.fantasy.user.service.EmailSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

/**
 * 基于 Redis 的邮箱验证码实现：
 * <ul>
 *     <li>6 位数字，默认 5 分钟有效，验证通过即失效</li>
 *     <li>同一邮箱 60 秒内不可重复获取</li>
 *     <li>最多允许输错 5 次，超过后必须重新获取</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailCodeServiceImpl implements EmailCodeService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;
    private final EmailSender emailSender;

    @Value("${fantasy.mail.code-ttl-seconds:300}")
    private int codeTtlSeconds;

    @Value("${fantasy.mail.resend-seconds:60}")
    private int resendSeconds;

    @Value("${fantasy.mail.max-attempts:5}")
    private int maxAttempts;

    @Override
    public EmailCodeResult send(String email, String sceneLabel) {
        String cooldownKey = RedisKeys.emailCooldown(email);
        Long remain = redisTemplate.getExpire(cooldownKey, TimeUnit.SECONDS);
        if (remain != null && remain > 0) {
            throw new BizException(ErrorCode.EMAIL_TOO_FREQUENT,
                    "验证码已发送，请 " + remain + " 秒后再试");
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        // 先真正发送，成功后再写入 Redis / 冷却，避免发送失败还占用额度
        emailSender.send(email, code, sceneLabel);

        redisTemplate.opsForValue().set(RedisKeys.emailCode(email), code, codeTtlSeconds, TimeUnit.SECONDS);
        redisTemplate.opsForValue().set(cooldownKey, "1", resendSeconds, TimeUnit.SECONDS);
        redisTemplate.delete(RedisKeys.emailAttempts(email));

        boolean expose = emailSender.isTestEmail(email) || emailSender.isMock();
        return new EmailCodeResult(EmailSender.mask(email), codeTtlSeconds, resendSeconds, expose ? code : null);
    }

    @Override
    public void verify(String email, String code) {
        String codeKey = RedisKeys.emailCode(email);
        String cached = redisTemplate.opsForValue().get(codeKey);
        if (cached == null) {
            throw BizException.of(ErrorCode.EMAIL_CODE_EXPIRED);
        }

        String attemptsKey = RedisKeys.emailAttempts(email);
        String attemptsValue = redisTemplate.opsForValue().get(attemptsKey);
        int attempts = attemptsValue == null ? 0 : Integer.parseInt(attemptsValue);
        if (attempts >= maxAttempts) {
            redisTemplate.delete(codeKey);
            redisTemplate.delete(attemptsKey);
            throw BizException.of(ErrorCode.EMAIL_TOO_MANY_ATTEMPTS);
        }

        if (!cached.equals(code)) {
            Long current = redisTemplate.opsForValue().increment(attemptsKey);
            if (current != null && current == 1L) {
                redisTemplate.expire(attemptsKey, codeTtlSeconds, TimeUnit.SECONDS);
            }
            int left = (int) Math.max(0, maxAttempts - (current == null ? 1 : current));
            throw new BizException(ErrorCode.EMAIL_CODE_INVALID,
                    left > 0 ? "验证码不正确，还可尝试 " + left + " 次" : "验证码错误次数过多，请重新获取");
        }

        redisTemplate.delete(codeKey);
        redisTemplate.delete(attemptsKey);
        redisTemplate.delete(RedisKeys.emailCooldown(email));
    }
}
