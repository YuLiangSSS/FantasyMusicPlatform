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
}
