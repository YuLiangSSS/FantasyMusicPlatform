package com.fantasy.user.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class AppConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // 说明：createTime / updateTime 的自动填充（MetaObjectHandler）统一放在
    // MybatisPlusConfig 里。这里曾重复定义了一份同名 Bean，导致应用启动时抛
    // BeanDefinitionOverrideException（bean 'metaObjectHandler' already defined）。
}
