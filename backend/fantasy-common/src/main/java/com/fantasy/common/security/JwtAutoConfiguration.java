package com.fantasy.common.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * JWT 自动装配（网关与各业务服务共用）
 *
 * <p>签名密钥的来源只有两条：生产用环境变量 {@code FANTASY_JWT_SECRET}，本地开发由
 * {@link DevSecretBootstrap} 在 Environment 里补齐 {@code .tools/dev-jwt-secret.txt} 的内容。
 * 这里只把配置交给 {@link JwtUtil} 校验，缺密钥时由 JwtUtil 抛错（fail-fast）。</p>
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtAutoConfiguration {

    @Bean
    public JwtUtil jwtUtil(JwtProperties properties) {
        return new JwtUtil(properties);
    }
}
