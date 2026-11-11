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

    /** 音频文件访问入口（默认本机网关；AI 服务按 audioUrl 下载上传的音频做语音识别） */
    private String mediaBaseUrl = "http://127.0.0.1:8080";

    /** library-service 地址：复用敏感词库做「常见违规词」扫描 */
    private String libraryBaseUrl = "http://127.0.0.1:8083";

    /** 语音识别（STT，OpenAI Whisper 兼容接口）：用于把上传的音频转成文字再审核 */
    private Stt stt = new Stt();

    /** 歌词生成 */
    private Lyrics lyrics = new Lyrics();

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

    @Data
    public static class Stt {
        /** 未配置密钥时跳过语音识别，只审核标题/歌词文本 */
        private boolean enabled = false;
        /** OpenAI 兼容地址，例如 https://api.openai.com/v1（会请求 {base-url}/audio/transcriptions） */
        private String baseUrl = "";
        /** 留空时复用主模型 api-key */
        private String apiKey = "";
        private String model = "whisper-1";
        private int timeoutSeconds = 90;
        /** 允许下载的音频上限（MB），与上传上限保持一致 */
        private int maxAudioMb = 100;
    }

    @Data
    public static class Lyrics {
        /** 单用户每日生成次数上限 */
        private int dailyQuota = 100;
        /** 生成歌词的 token 上限（歌词比审核长很多） */
        private int maxTokens = 1200;
        private double temperature = 0.8D;
        /**
         * 是否先按「歌名+歌手」检索原版歌词，命中就直接返回。
         * 关掉后行为与旧版一致：一律由大模型原创。
         */
        private boolean matchOriginal = true;
    }
}
