package com.fantasy.common.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 相关配置（从 Nacos 配置中心读取）
 */
@Data
@ConfigurationProperties(prefix = "fantasy.jwt")
public class JwtProperties {

    /** 签名密钥，长度需 >= 32 字节 */
    private String secret = "fantasy-music-platform-secret-key-2026-please-change-me";

    /** 过期时间（小时） */
    private long expireHours = 168;

    /** 请求头名称 */
    private String header = "Authorization";

    /** token 前缀 */
    private String prefix = "Bearer ";
}
