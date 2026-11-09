package com.fantasy.user.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 支付通道配置（VIP 订单）。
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
 * </pre>
 * 未启用时 {@code payOrder} 自动回退到 MOCK，演示环境不受影响。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "fantasy.pay")
public class PayProperties {

    private final Alipay alipay = new Alipay();
    private final Wxpay wxpay = new Wxpay();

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
    }
}
