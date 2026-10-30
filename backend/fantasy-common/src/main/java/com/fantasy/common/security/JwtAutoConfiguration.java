package com.fantasy.common.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.util.StringUtils;

/**
 * JWT 自动装配（网关与各业务服务共用）
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtAutoConfiguration {

    @Bean
    public JwtUtil jwtUtil(JwtProperties properties, Environment environment) {
        String secret = properties.getSecret();
        // 非生产环境允许从 .tools/dev-jwt-secret.txt 兜底，这样在 IDEA 里直接 Run main 类也能启动；
        // 生产（prod profile）永远只认环境变量，缺了就 fail-fast
        if (!StringUtils.hasText(secret) && !environment.acceptsProfiles(Profiles.of("prod"))) {
            String local = LocalDevSecrets.jwtSecret();
            if (local != null) {
                log.info("[鉴权] 未配置 FANTASY_JWT_SECRET，使用 .tools/dev-jwt-secret.txt 作为本地开发密钥");
                secret = local;
            }
        }
        properties.setSecret(secret);
        return new JwtUtil(properties);
    }
}
