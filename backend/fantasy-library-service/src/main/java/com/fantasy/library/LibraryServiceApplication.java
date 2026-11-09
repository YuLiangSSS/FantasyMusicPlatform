package com.fantasy.library;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 幻乐 Fantasy Music - 收藏与歌单服务（MySQL 存储）
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.fantasy.library.client")
@MapperScan("com.fantasy.library.mapper")
@EnableScheduling
@SpringBootApplication(scanBasePackages = "com.fantasy")
public class LibraryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(LibraryServiceApplication.class, args);
    }
}
