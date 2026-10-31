package com.fantasy.user.pay;

import com.fantasy.user.config.PayProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 支付宝网页支付（alipay.trade.page.pay）通道。
 *
 * <p>流程：下单 → 本服务生成带签名的跳转 URL → 用户浏览器在支付宝沙箱完成付款 →
 * 支付宝异步回调 {@code /api/user/pay/alipay/notify} → 验签 + 校验金额 → 订单置 PAID 并延长 VIP。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlipayPayService {

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 商品码：电脑网站支付固定值 */
    private static final String PRODUCT_CODE = "FAST_INSTANT_TRADE_PAY";

    private final PayProperties payProperties;
    private final AlipayRsa2 rsa2;

    public boolean isEnabled() {
        PayProperties.Alipay cfg = payProperties.getAlipay();
        return cfg.isEnabled()
                && StringUtils.hasText(cfg.getAppId())
                && StringUtils.hasText(cfg.getPrivateKey())
                && StringUtils.hasText(cfg.getPublicKey());
    }

    /**
     * 生成电脑网站支付的跳转地址。
     *
     * @param orderNo 商户订单号（t_vip_order.order_no）
     * @param amount  金额（元，两位小数）
     * @param subject 标题
     */
    public String buildPayUrl(String orderNo, BigDecimal amount, String subject) {
        if (!isEnabled()) {
            throw new IllegalStateException("支付宝通道未配置");
        }
        PayProperties.Alipay cfg = payProperties.getAlipay();
        String bizContent = "{\"out_trade_no\":\"" + orderNo + "\","
                + "\"total_amount\":\"" + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + "\","
                + "\"subject\":\"" + subject + "\","
                + "\"product_code\":\"" + PRODUCT_CODE + "\"}";

        Map<String, String> params = new TreeMap<>();
        params.put("app_id", cfg.getAppId());
        params.put("method", "alipay.trade.page.pay");
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(TIMESTAMP));
        params.put("version", "1.0");
        params.put("biz_content", bizContent);
        if (StringUtils.hasText(cfg.getNotifyUrl())) {
            params.put("notify_url", cfg.getNotifyUrl());
        }
        if (StringUtils.hasText(cfg.getReturnUrl())) {
            params.put("return_url", cfg.getReturnUrl());
        }
        String sign = rsa2.sign(params, cfg.getPrivateKey());
        params.put("sign", sign);

        StringBuilder url = new StringBuilder(cfg.getGateway());
        url.append('?');
        boolean first = true;
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (!first) {
                url.append('&');
            }
            first = false;
            url.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
        }
        log.info("[支付宝] 生成支付链接 orderNo={} amount={}", orderNo, amount);
        return url.toString();
    }

    /**
     * 回调验签。
     *
     * <p>支付宝沙箱控制台里同时能看到「应用公钥」和「支付宝公钥」，两者长得很像、极易配反，
     * 因此 {@code fantasy.pay.alipay.public-key} 支持用英文逗号写多个候选（每段一个 base64），
     * 逐个尝试，命中任意一个即通过。生产环境建议只留真正的「支付宝公钥」。</p>
     */
    public boolean verifyNotify(Map<String, String> params) {
        if (!isEnabled() || params == null || params.isEmpty()) {
            return false;
        }
        LinkedHashMap<String, String> sorted = new LinkedHashMap<>(params);
        for (String candidate : candidates(payProperties.getAlipay().getPublicKey())) {
            if (rsa2.verify(sorted, candidate)) {
                return true;
            }
        }
        log.warn("[支付宝] 回调验签失败（已尝试 {} 个候选公钥）", candidates(payProperties.getAlipay().getPublicKey()).length);
        return false;
    }

    /** 把配置里的多个公钥拆开（支持逗号 / 分号 / 换行分隔） */
    private static String[] candidates(String raw) {
        if (!StringUtils.hasText(raw)) {
            return new String[0];
        }
        return raw.split("[,;\\s]+");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
