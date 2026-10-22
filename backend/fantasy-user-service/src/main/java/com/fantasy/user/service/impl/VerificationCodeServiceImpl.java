package com.fantasy.user.service.impl;

import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.user.constant.VerifyChannel;
import com.fantasy.user.dto.VerifyCodeResult;
import com.fantasy.user.service.VerificationCodeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 基于 Redis 的验证码实现：
 * <ul>
 *     <li>6 位数字，默认 5 分钟有效，验证通过即失效</li>
 *     <li>同一渠道 60 秒内不可重复获取（前端倒计时与之对应）</li>
 *     <li>单个验证码最多允许输错 5 次，超过后必须重新获取</li>
 *     <li>验证码与用户 ID 绑定，换绑他人账号无法复用</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VerificationCodeServiceImpl implements VerificationCodeService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^1[3-9]\\d{9}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;

    @Value("${fantasy.security.code-ttl-seconds:300}")
    private int codeTtlSeconds;

    @Value("${fantasy.security.resend-seconds:60}")
    private int resendSeconds;

    @Value("${fantasy.security.max-attempts:5}")
    private int maxAttempts;

    /** 本地演示环境把验证码回显给前端；接入真实短信 / 邮件后置为 false */
    @Value("${fantasy.security.expose-code:false}")
    private boolean exposeCode;

    @Override
    public VerifyCodeResult send(Long userId, VerifyChannel channel, String target) {
        validateTarget(channel, target);
        String cooldownKey = RedisKeys.verifyCooldown(userId, channel.name());
        Long remain = redisTemplate.getExpire(cooldownKey, TimeUnit.SECONDS);
        if (remain != null && remain > 0) {
            throw new BizException(ErrorCode.VERIFY_CODE_TOO_FREQUENT,
                    "验证码已发送，请 " + remain + " 秒后再试");
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        // 值格式：userId:code，避免验证码被跨账号复用
        redisTemplate.opsForValue().set(RedisKeys.verifyCode(channel.name(), target),
                userId + ":" + code, codeTtlSeconds, TimeUnit.SECONDS);
        redisTemplate.opsForValue().set(cooldownKey, "1", resendSeconds, TimeUnit.SECONDS);
        redisTemplate.delete(RedisKeys.verifyAttempts(channel.name(), target));

        // 演示项目没有接入短信 / 邮件通道，用日志模拟下发
        log.info("[验证码下发] userId={} channel={} target={} code={} ttl={}s",
                userId, channel.name(), mask(channel, target), code, codeTtlSeconds);

        return new VerifyCodeResult(channel.name(), mask(channel, target),
                codeTtlSeconds, resendSeconds, exposeCode ? code : null);
    }

    @Override
    public void verify(Long userId, VerifyChannel channel, String target, String code) {
        String codeKey = RedisKeys.verifyCode(channel.name(), target);
        String cached = redisTemplate.opsForValue().get(codeKey);
        if (cached == null) {
            throw BizException.of(ErrorCode.VERIFY_CODE_EXPIRED);
        }

        String attemptsKey = RedisKeys.verifyAttempts(channel.name(), target);
        String attemptsValue = redisTemplate.opsForValue().get(attemptsKey);
        int attempts = attemptsValue == null ? 0 : Integer.parseInt(attemptsValue);
        if (attempts >= maxAttempts) {
            redisTemplate.delete(codeKey);
            redisTemplate.delete(attemptsKey);
            throw BizException.of(ErrorCode.VERIFY_CODE_TOO_MANY_ATTEMPTS);
        }

        int split = cached.indexOf(':');
        if (split < 0 || !cached.substring(0, split).equals(String.valueOf(userId))) {
            // 验证码属于其他账号，直接拒绝且不计入该用户的错误次数
            throw BizException.of(ErrorCode.VERIFY_CODE_INVALID);
        }
        String expected = cached.substring(split + 1);
        if (!expected.equals(code)) {
            Long current = redisTemplate.opsForValue().increment(attemptsKey);
            if (current != null && current == 1L) {
                redisTemplate.expire(attemptsKey, codeTtlSeconds, TimeUnit.SECONDS);
            }
            int left = (int) Math.max(0, maxAttempts - (current == null ? 1 : current));
            throw new BizException(ErrorCode.VERIFY_CODE_INVALID,
                    left > 0 ? "验证码不正确，还可尝试 " + left + " 次" : "验证码错误次数过多，请重新获取");
        }

        // 校验通过立即失效，防止重放
        redisTemplate.delete(codeKey);
        redisTemplate.delete(attemptsKey);
        redisTemplate.delete(RedisKeys.verifyCooldown(userId, channel.name()));
    }

    private void validateTarget(VerifyChannel channel, String target) {
        boolean valid = channel == VerifyChannel.EMAIL
                ? EMAIL_PATTERN.matcher(target).matches()
                : PHONE_PATTERN.matcher(target).matches();
        if (!valid) {
            throw new BizException(channel.label() + "格式不正确");
        }
    }

    /** 脱敏展示：邮箱保留首字符，手机号保留前 3 后 4 */
    public static String mask(VerifyChannel channel, String target) {
        if (target == null || target.isBlank()) {
            return "";
        }
        if (channel == VerifyChannel.PHONE) {
            return target.length() >= 7
                    ? target.substring(0, 3) + "****" + target.substring(target.length() - 4)
                    : target;
        }
        int at = target.indexOf('@');
        if (at <= 0) {
            return target;
        }
        String name = target.substring(0, at);
        String prefix = name.length() <= 2 ? name.charAt(0) + "***" : name.substring(0, 2) + "***";
        return prefix + target.substring(at);
    }
}
