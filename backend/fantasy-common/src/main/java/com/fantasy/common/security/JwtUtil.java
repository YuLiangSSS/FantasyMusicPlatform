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

    private final SecretKey key;
    private final long expireMillis;
    private final String prefix;

    public JwtUtil(JwtProperties properties) {
        byte[] bytes = properties.getSecret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("fantasy.jwt.secret 长度必须不少于 32 字节");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expireMillis = properties.getExpireHours() * 60L * 60L * 1000L;
        this.prefix = properties.getPrefix();
    }

    /** 签发 token，返回 jti 用于登出黑名单 */
    public String createToken(Long userId, String username, String role, String jti) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + expireMillis);
        return Jwts.builder()
                .id(jti)
                .subject(String.valueOf(userId))
                .claim(CLAIM_USER_ID, userId)
                .claim(CLAIM_USERNAME, username)
                .claim(CLAIM_ROLE, role == null ? "USER" : role)
                .issuedAt(now)
                .expiration(exp)
                .signWith(key)
                .compact();
    }

    public String createToken(Long userId, String username, String role) {
        return createToken(userId, username, role, UUID.randomUUID().toString().replace("-", ""));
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
