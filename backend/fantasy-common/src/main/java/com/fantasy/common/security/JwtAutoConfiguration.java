package com.fantasy.common.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * JWT 自动装配（网关与各业务服务共用）。
 *
 * <p>这里刻意不做「缺密钥就自动生成」：本地开发用的密钥由 {@link DevSecretBootstrap}
 * （{@code EnvironmentPostProcessor}，只对源码工程内直接 Run 生效）在更早的阶段补齐，
 * 命令行启动由 {@code scripts\start-dev.ps1} 用 {@code -D} 传入。
 * 到了这个 Bean 里还没有密钥，就说明是真正的配置缺失，交给 {@link JwtUtil} 启动失败。</p>
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtAutoConfiguration {

    @Bean
    public JwtUtil jwtUtil(JwtProperties properties) {
        return new JwtUtil(properties);
    }
}
