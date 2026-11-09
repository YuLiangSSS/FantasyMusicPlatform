package com.fantasy.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 服务配置（全部可通过环境变量覆盖，密钥绝不写进仓库）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "fantasy.ai")
public class AiProperties {

    /** 总开关；关掉后所有 AI 接口返回「未启用」 */
    private boolean enabled = true;

    /** OpenAI 兼容地址，默认火山方舟 */
    private String baseUrl = "https://ark.cn-beijing.volces.com/api/v3";

    /** 密钥；留空时依次尝试环境变量 ARK_API_KEY / DEEPSEEK_API_KEY / 本地 .tools/ai-key.txt */
    private String apiKey = "";

    /** 本地密钥文件（相对服务启动目录，向上找两级；文件已被 gitignore） */
    private String keyFile = ".tools/ai-key.txt";

    /** 模型或推理接入点 ID */
    private String model = "doubao-seed-2-1-lite-260915";

    private int timeoutSeconds = 20;

    private int maxTokens = 300;

    private double temperature = 0D;

    /**
     * 是否开启模型「深度思考」。豆包 Seed 系列默认开启，实测审核场景下
     * 关闭后延迟从 4~8 秒降到 1~2 秒，判定结果一致，所以默认关闭。
     */
    private boolean thinkingEnabled = false;

    private Moderation moderation = new Moderation();

    @Data
    public static class Moderation {
        /** 是否启用评论/动态的 AI 语义复核 */
        private boolean enabled = true;
        /** 相同文本判定结果缓存（秒） */
        private long cacheTtlSeconds = 86400L;
        /** 单用户每日调用上限 */
        private int dailyQuota = 200;
        /** 超长文本截断，避免烧 token */
        private int maxInputChars = 1500;
    }
}
