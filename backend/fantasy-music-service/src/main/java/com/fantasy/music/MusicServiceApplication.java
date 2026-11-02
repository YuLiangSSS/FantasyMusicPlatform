package com.fantasy.music;

import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 幻乐 Fantasy Music - 曲库服务（音乐信息存储在 Redis）
 */
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "com.fantasy.music.client")
@SpringBootApplication(scanBasePackages = "com.fantasy")
public class MusicServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(MusicServiceApplication.class, args);
    }
}
