package com.fantasy.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.Getter;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * JWT 工具：签发 / 解析
 */
@Getter
public class JwtUtil {

    public static final String CLAIM_USER_ID = "uid";
    public static final String CLAIM_USERNAME = "username";
    public static final String CLAIM_ROLE = "role";
    /** 令牌版本号（改密后自增，旧 JWT 立即失效） */
    public static final String CLAIM_TOKEN_VERSION = "tv";

    /** 历史示例密钥（已随仓库公开，只用于拒绝，不再作为可用默认值） */
    public static final String LEGACY_DEFAULT_SECRET = "fantasy-music-platform-secret-key-2026-please-change-me";

    private final SecretKey key;
    private final long expireMillis;
    private final String prefix;

    public JwtUtil(JwtProperties properties) {
        String secret = properties.getSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("未配置签名密钥 fantasy.jwt.secret：请注入环境变量 FANTASY_JWT_SECRET"
                    + "（或 -Dfantasy.jwt.secret=...），长度不少于 32 字节；"
                    + "本地开发在源码工程里直接 Run（或 scripts\\start-dev.ps1）会自动生成 .tools\\dev-jwt-secret.txt");
        }
        if (LEGACY_DEFAULT_SECRET.equals(secret)) {
            throw new IllegalStateException("fantasy.jwt.secret 仍是随仓库公开的历史示例密钥，任何人都能伪造登录态。"
                    + "请轮换为随机密钥：scripts\\start-dev.ps1 会自动生成，生产环境请设置 FANTASY_JWT_SECRET");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("fantasy.jwt.secret 长度必须不少于 32 字节（当前 " + bytes.length + " 字节）");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expireMillis = properties.getExpireHours() * 60L * 60L * 1000L;
        this.prefix = properties.getPrefix();
    }

    /** 签发 token，返回 jti 用于登出黑名单（tokenVersion 写入 tv 声明） */
    public String createToken(Long userId, String username, String role, String jti, Integer tokenVersion) {
        return createToken(userId, username, role, jti, tokenVersion, expireMillis);
    }

    /** 签发 token，可自定义有效期（毫秒）：记住登录 30 天 / 后台 8 小时 */
    public String createToken(Long userId, String username, String role, String jti,
                              Integer tokenVersion, long customExpireMillis) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + customExpireMillis);
        return Jwts.builder()
                .id(jti)
                .subject(String.valueOf(userId))
                .claim(CLAIM_USER_ID, userId)
                .claim(CLAIM_USERNAME, username)
                .claim(CLAIM_ROLE, role == null ? "USER" : role)
                .claim(CLAIM_TOKEN_VERSION, tokenVersion == null ? 0 : tokenVersion)
                .issuedAt(now)
                .expiration(exp)
                .signWith(key)
                .compact();
    }

    public String createToken(Long userId, String username, String role) {
        return createToken(userId, username, role, UUID.randomUUID().toString().replace("-", ""), 0);
    }

    /** 解析 token，失败返回 null */
    public JwtUser parse(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        try {
            Claims claims = Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(stripPrefix(token)).getPayload();
            Long uid = claims.get(CLAIM_USER_ID, Number.class) == null
                    ? Long.valueOf(claims.getSubject())
                    : claims.get(CLAIM_USER_ID, Number.class).longValue();
            JwtUser user = new JwtUser();
            user.setUserId(uid);
            user.setUsername(claims.get(CLAIM_USERNAME, String.class));
            user.setRole(claims.get(CLAIM_ROLE, String.class));
            user.setJti(claims.getId());
            user.setExpireAt(claims.getExpiration() == null ? 0 : claims.getExpiration().getTime());
            Number tv = claims.get(CLAIM_TOKEN_VERSION, Number.class);
            user.setTokenVersion(tv == null ? 0 : tv.intValue());
            return user;
        } catch (Exception e) {
            return null;
        }
    }

    public String stripPrefix(String token) {
        if (token == null) {
            return null;
        }
        String t = token.trim();
        if (prefix != null && !prefix.isBlank() && t.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return t.substring(prefix.length()).trim();
        }
        if (t.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return t.substring(7).trim();
        }
        return t;
    }

    public long getExpireSeconds() {
        return expireMillis / 1000;
    }

    public static long remainingSeconds(long expireAt) {
        long remain = expireAt / 1000 - Instant.now().getEpochSecond();
        return Math.max(remain, 0);
    }
}
