package com.fantasy.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 幻乐 Fantasy Music - AI 能力服务。
 *
 * <p>第一版只做「内容安全语义复核」：调用火山方舟（或任意 OpenAI 兼容）大模型，
 * 对评论、动态、歌单名等文本做违规判定，作为敏感词库之后的第二道防线。</p>
 *
 * <p>设计原则：AI 只提供"建议"，不可用时一律放行（fail-open），
 * 绝不能因为模型挂了导致用户发不出内容。</p>
 */
@EnableDiscoveryClient
@SpringBootApplication(scanBasePackages = "com.fantasy")
public class AiServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiServiceApplication.class, args);
    }
}
