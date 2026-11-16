package com.fantasy.common.security;

import lombok.Data;

import java.io.Serializable;

/**
 * JWT 解析后的登录用户信息
 */
@Data
public class JwtUser implements Serializable {

    private Long userId;
    private String username;
    private String role;
    private String jti;
    private long expireAt;
    /** 令牌版本号：与库/Redis 中用户版本比较，改密后旧令牌失效（null 视为 0） */
    private Integer tokenVersion;
}
