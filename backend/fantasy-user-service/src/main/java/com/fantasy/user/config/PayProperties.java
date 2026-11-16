package com.fantasy.user.config;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * 支付通道配置（星币充值）。
 *
 * <p>密钥一律从环境变量注入，仓库里不出现任何私钥：
 * <pre>
 * FANTASY_PAY_ALIPAY_ENABLED=true
 * FANTASY_PAY_ALIPAY_APP_ID=9021...
 * FANTASY_PAY_ALIPAY_PRIVATE_KEY=&lt;应用私钥 PKCS#8 的 base64，单行，去掉 PEM 头尾&gt;
 * FANTASY_PAY_ALIPAY_PUBLIC_KEY=&lt;支付宝公钥 base64 单行&gt;
 * FANTASY_PAY_ALIPAY_GATEWAY=https://openapi-sandbox.dl.alipaydev.com/gateway.do
 * FANTASY_PAY_ALIPAY_NOTIFY_URL=http://&lt;公网地址&gt;/api/user/pay/alipay/notify
 * FANTASY_PAY_ALIPAY_RETURN_URL=http://&lt;公网地址&gt;/vip
 *
 * FANTASY_PAY_WXPAY_ENABLED=true
 * FANTASY_PAY_WXPAY_APP_ID=wx...
 * FANTASY_PAY_WXPAY_MCH_ID=1558...
 * FANTASY_PAY_WXPAY_SERIAL_NO=&lt;商户 API 证书序列号&gt;
 * FANTASY_PAY_WXPAY_API_V3_KEY=&lt;32 位 APIv3 密钥&gt;
 * FANTASY_PAY_WXPAY_PRIVATE_KEY=&lt;apiclient_key.pem 内容&gt;
 * FANTASY_PAY_WXPAY_NOTIFY_URL=http://&lt;公网地址&gt;/api/user/pay/wechat/notify
 * </pre>
 * 未启用时星币充值会提示「未配置」，演示仍可用模拟通道。</p>
 *
 * <p><b>本地兜底</b>：IDEA 里直接 Run 不会经过 start-backend.ps1，因此拿不到
 * {@code .tools/local/pay/server.env} 里的密钥（表现为「微信支付未配置」）。
 * 这里在启动时补一次：若关键字段为空且该文件存在，就把里面的 KEY=VALUE 读进来。
 * 服务器上没有这个文件，生产仍只认环境变量。</p>
 */
@Slf4j
@Data
@Component
@ConfigurationProperties(prefix = "fantasy.pay")
public class PayProperties {

    private static final String LOCAL_ENV_FILE = ".tools/local/pay/server.env";

    private final Alipay alipay = new Alipay();
    private final Wxpay wxpay = new Wxpay();

    /** 本地开发兜底：环境变量缺失时读取 .tools/local/pay/server.env */
    @PostConstruct
    void loadLocalPayEnvFallback() {
        if (StringUtils.hasText(wxpay.getMchId()) && StringUtils.hasText(alipay.getAppId())) {
            return;
        }
        Path path = Paths.get(LOCAL_ENV_FILE);
        if (!Files.isRegularFile(path)) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            int loaded = 0;
            for (String line : lines) {
                String text = line.trim();
                if (text.isEmpty() || text.startsWith("#") || !text.contains("=")) {
                    continue;
                }
                String key = text.substring(0, text.indexOf('=')).trim();
                String value = text.substring(text.indexOf('=') + 1).trim();
                if (!StringUtils.hasText(value)) {
                    continue;
                }
                if (applyEnv(key, value)) {
                    loaded++;
                }
            }
            log.info("[支付配置] 从 {} 读取了 {} 项（本地开发兜底；生产只认环境变量）", LOCAL_ENV_FILE, loaded);
        } catch (IOException e) {
            log.warn("[支付配置] 读取 {} 失败：{}", LOCAL_ENV_FILE, e.getMessage());
        }
    }

    /** 只补齐空字段，已由环境变量注入了的不覆盖 */
    private boolean applyEnv(String key, String value) {
        switch (key) {
            case "FANTASY_PAY_ALIPAY_ENABLED" -> { alipay.setEnabled(Boolean.parseBoolean(value)); return true; }
            case "FANTASY_PAY_ALIPAY_APP_ID" -> { if (!StringUtils.hasText(alipay.getAppId())) alipay.setAppId(value); return true; }
            case "FANTASY_PAY_ALIPAY_PRIVATE_KEY" -> { if (!StringUtils.hasText(alipay.getPrivateKey())) alipay.setPrivateKey(value); return true; }
            case "FANTASY_PAY_ALIPAY_PUBLIC_KEY" -> { if (!StringUtils.hasText(alipay.getPublicKey())) alipay.setPublicKey(value); return true; }
            case "FANTASY_PAY_ALIPAY_GATEWAY" -> { if (!StringUtils.hasText(alipay.getGateway())) alipay.setGateway(value); return true; }
            case "FANTASY_PAY_ALIPAY_NOTIFY_URL" -> { if (!StringUtils.hasText(alipay.getNotifyUrl())) alipay.setNotifyUrl(value); return true; }
            case "FANTASY_PAY_ALIPAY_RETURN_URL" -> { if (!StringUtils.hasText(alipay.getReturnUrl())) alipay.setReturnUrl(value); return true; }
            case "FANTASY_PAY_WXPAY_ENABLED" -> { wxpay.setEnabled(Boolean.parseBoolean(value)); return true; }
            case "FANTASY_PAY_WXPAY_APP_ID" -> { if (!StringUtils.hasText(wxpay.getAppId())) wxpay.setAppId(value); return true; }
            case "FANTASY_PAY_WXPAY_MCH_ID" -> { if (!StringUtils.hasText(wxpay.getMchId())) wxpay.setMchId(value); return true; }
            case "FANTASY_PAY_WXPAY_SERIAL_NO" -> { if (!StringUtils.hasText(wxpay.getSerialNo())) wxpay.setSerialNo(value); return true; }
            case "FANTASY_PAY_WXPAY_API_V3_KEY" -> { if (!StringUtils.hasText(wxpay.getApiV3Key())) wxpay.setApiV3Key(value); return true; }
            case "FANTASY_PAY_WXPAY_PRIVATE_KEY" -> { if (!StringUtils.hasText(wxpay.getPrivateKey())) wxpay.setPrivateKey(value); return true; }
            case "FANTASY_PAY_WXPAY_NOTIFY_URL" -> { if (!StringUtils.hasText(wxpay.getNotifyUrl())) wxpay.setNotifyUrl(value); return true; }
            case "FANTASY_PAY_WXPAY_GATEWAY" -> { if (!StringUtils.hasText(wxpay.getGateway())) wxpay.setGateway(value); return true; }
            default -> { return false; }
        }
    }

    @Data
    public static class Alipay {
        /** 是否启用支付宝沙箱/正式通道 */
        private boolean enabled;
        private String appId;
        /** 应用私钥（PKCS#8 base64，无 PEM 头尾、无换行） */
        private String privateKey;
        /** 支付宝公钥（用于验签回调），不是应用公钥 */
        private String publicKey;
        private String gateway = "https://openapi-sandbox.dl.alipaydev.com/gateway.do";
        private String notifyUrl;
        private String returnUrl;
    }

    /**
     * 微信支付（APIv3 Native 扫码）。
     *
     * <pre>
     * FANTASY_PAY_WXPAY_ENABLED=true
     * FANTASY_PAY_WXPAY_APP_ID=wx74862e0dfcf69954
     * FANTASY_PAY_WXPAY_MCH_ID=1558950191
     * FANTASY_PAY_WXPAY_SERIAL_NO=&lt;商户 API 证书序列号&gt;
     * FANTASY_PAY_WXPAY_API_V3_KEY=&lt;32 位 APIv3 密钥&gt;
     * FANTASY_PAY_WXPAY_PRIVATE_KEY=&lt;apiclient_key.pem 内容，PEM 或单行 base64 均可&gt;
     * FANTASY_PAY_WXPAY_NOTIFY_URL=http://&lt;公网地址&gt;/api/user/pay/wechat/notify
     * </pre>
     */
    @Data
    public static class Wxpay {
        private boolean enabled;
        private String appId;
        private String mchId;
        private String apiV3Key;
        private String serialNo;
        /** 商户私钥 apiclient_key.pem 内容（PKCS#8 PEM，或去掉头尾的 base64 单行） */
        private String privateKey;
        private String notifyUrl;
        private String gateway = "https://api.mch.weixin.qq.com";
        /**
         * 微信侧实际扣款金额（元）。
         *
         * <p>星币充值走微信支付时统一按这个金额下单，订单本身仍按套餐金额记录
         * （星币数量、退款、对账都以订单为准）。用于演示 / 验收场景：
         * 充多少星币都只付 0.01 元（微信 Native 下单允许的最小金额）。</p>
         *
         * <p>设为 0 或负数即关闭，恢复「按订单金额收款」。生产请务必设为 0。</p>
         */
        private BigDecimal payAmountYuan = new BigDecimal("0.01");
    }
}
