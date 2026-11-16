package com.fantasy.common.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 相关配置（从 Nacos 配置中心读取）
 */
@Data
@ConfigurationProperties(prefix = "fantasy.jwt")
public class JwtProperties {

    /**
     * 签名密钥，长度需 >= 32 字节。
     * <p>刻意不提供默认值：历史示例密钥已随仓库公开，任何拿到代码的人都能用它伪造管理员 token，
     * 所以必须通过环境变量 {@code FANTASY_JWT_SECRET} 或 {@code -Dfantasy.jwt.secret=...} 注入，
     * 缺失或仍是示例值时启动直接失败（见 {@link JwtUtil}）。本地 dev 由
     * {@code scripts\start-dev.ps1} 自动生成并持久化到 {@code .tools/dev-jwt-secret.txt}。</p>
     */
    private String secret;

    /** 过期时间（小时），默认 7 天 */
    private long expireHours = 168;

    /** 勾选「记住登录」时的有效期（小时），默认 30 天 */
    private long rememberExpireHours = 720;

    /** 后台管理员令牌有效期（小时），默认 8 小时 */
    private long adminExpireHours = 8;

    /** 请求头名称 */
    private String header = "Authorization";

    /** token 前缀 */
    private String prefix = "Bearer ";
}
