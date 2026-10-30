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

    /** 过期时间（小时） */
    private long expireHours = 168;

    /** 请求头名称 */
    private String header = "Authorization";

    /** token 前缀 */
    private String prefix = "Bearer ";
}
