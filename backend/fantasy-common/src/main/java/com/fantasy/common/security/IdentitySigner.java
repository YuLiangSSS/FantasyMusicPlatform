package com.fantasy.common.security;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * 网关 → 下游服务的身份头签名。
 *
 * <p>网关解析 JWT 后会把 userId / username / role 放进请求头透传给业务服务。
 * 如果下游无条件信任这些头，任何人直连 8081/8083 就能冒充任意用户（含管理员）。
 * 这里用服务间共享密钥（{@code fantasy.internal.key}）对「身份头 + 时间戳」做 HMAC-SHA256，
 * 下游只接受签名有效且时间戳在 ±5 分钟内的请求，超时窗口用来防重放。</p>
 */
public final class IdentitySigner {

    /** 允许的时间戳偏差（秒）：超出即视为重放 */
    public static final long MAX_SKEW_SECONDS = 300L;

    private static final String ALGORITHM = "HmacSHA256";

    private IdentitySigner() {
    }

    public static long nowSeconds() {
        return System.currentTimeMillis() / 1000L;
    }

    /** 生成身份头签名；secret 为空时抛异常，避免「空密钥签名」这种自欺欺人的状态 */
    public static String sign(String secret, Long userId, String username, String role, long timestamp) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("fantasy.internal.key 未配置，无法签发身份头签名");
        }
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            byte[] digest = mac.doFinal(payload(userId, username, role, timestamp).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("身份头签名失败", e);
        }
    }

    /** 校验下游收到的身份头；任何一项缺失或过期都返回 false */
    public static boolean verify(String secret, Long userId, String username, String role,
                                 String timestampHeader, String signature) {
        if (secret == null || secret.isBlank() || userId == null
                || timestampHeader == null || timestampHeader.isBlank()
                || signature == null || signature.isBlank()) {
            return false;
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        if (Math.abs(nowSeconds() - timestamp) > MAX_SKEW_SECONDS) {
            return false;
        }
        String expected = sign(secret, userId, username, role, timestamp);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signature.trim().getBytes(StandardCharsets.UTF_8));
    }

    /** 密钥是否可用：非空、长度 >= 16、且不是随仓库公开的历史示例值 */
    public static boolean isUsable(String secret) {
        return secret != null && !secret.isBlank() && secret.length() >= 16
                && !secret.equals(InternalKeyHints.LEGACY_DEFAULT);
    }

    /** 历史示例密钥（已随仓库公开，只用于拒绝，不再作为可用的默认值） */
    public static final class InternalKeyHints {
        public static final String LEGACY_DEFAULT = "fantasy-internal-key-2026-please-change-me";

        private InternalKeyHints() {
        }
    }

    private static String payload(Long userId, String username, String role, long timestamp) {
        return String.valueOf(userId) + '\n'
                + (username == null ? "" : username) + '\n'
                + (role == null ? "" : role) + '\n'
                + timestamp;
    }
}
