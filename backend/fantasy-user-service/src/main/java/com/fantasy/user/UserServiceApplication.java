package com.fantasy.user;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 幻乐 Fantasy Music - 用户服务
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.fantasy.user.client")
@MapperScan("com.fantasy.user.mapper")
@EnableScheduling
@SpringBootApplication(scanBasePackages = "com.fantasy")
public class UserServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserServiceApplication.class, args);
    }
}
