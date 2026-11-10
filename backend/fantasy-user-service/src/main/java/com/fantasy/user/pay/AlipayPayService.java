package com.fantasy.user.pay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.user.config.PayProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** 商品码：电脑网站支付固定值 */
    private static final String PRODUCT_CODE = "FAST_INSTANT_TRADE_PAY";
    /** 交易相对超时：沙箱要求 ≤15 小时，这里统一 1 小时（正式环境同样合法） */
    private static final String TIMEOUT_EXPRESS = "1h";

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
     * 是否沙箱环境（网关域名里带 alipaydev）。
     *
     * <p>沙箱下「当面付 precreate」生成的 {@code qr.alipay.com} 二维码经常扫不动，
     * 而且它和「电脑网站支付」用同一个 out_trade_no 时，收银台会报「订单无效」。
     * 所以沙箱环境只用收银台链接（浏览器里用沙箱买家账号付款），不混用当面付。</p>
     */
    public boolean isSandbox() {
        String gateway = payProperties.getAlipay().getGateway();
        return StringUtils.hasText(gateway) && gateway.toLowerCase(java.util.Locale.ROOT).contains("alipaydev");
    }

    /**
     * 回调里的 app_id 是否属于本应用：验签只证明通知来自支付宝，
     * 不校验 app_id 的话，别人在自己商户号下构造的合法通知也能命中我们的订单号。
     */
    public boolean matchesAppId(String notifyAppId) {
        String configured = payProperties.getAlipay().getAppId();
        if (!StringUtils.hasText(configured)) {
            return false;
        }
        return configured.equals(notifyAppId);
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
        // 显式给相对超时：沙箱环境要求 timeout_express 不超过当前时间 15 小时，
        // 不传时支付宝会按很长（15 天）的默认值建交易，沙箱收银台在提交付款时就会报
        // 「系统有点儿忙 / 订单无效」。这里统一给 1 小时，正式环境同样合法。
        String bizContent = "{\"out_trade_no\":\"" + orderNo + "\","
                + "\"total_amount\":\"" + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + "\","
                + "\"subject\":\"" + subject + "\","
                + "\"timeout_express\":\"" + TIMEOUT_EXPRESS + "\","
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
     * 当面付-扫码支付：调用 {@code alipay.trade.precreate} 拿到二维码内容（qr_code）。
     *
     * <p>沙箱应用如果没有签约「当面付」产品，这里会返回 null，前端就退化为
     * “把收银台链接画成二维码” + 跳转按钮，不让功能直接不可用。</p>
     *
     * @return 二维码里要编码的字符串（一般是 https://qr.alipay.com/xxx），失败返回 null
     */
    public String precreate(String orderNo, BigDecimal amount, String subject) {
        if (!isEnabled()) {
            return null;
        }
        PayProperties.Alipay cfg = payProperties.getAlipay();
        String bizContent = "{\"out_trade_no\":\"" + orderNo + "\","
                + "\"total_amount\":\"" + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + "\","
                + "\"subject\":\"" + subject + "\","
                + "\"timeout_express\":\"" + TIMEOUT_EXPRESS + "\"}";
        Map<String, String> params = new TreeMap<>();
        params.put("app_id", cfg.getAppId());
        params.put("method", "alipay.trade.precreate");
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(TIMESTAMP));
        params.put("version", "1.0");
        params.put("biz_content", bizContent);
        if (StringUtils.hasText(cfg.getNotifyUrl())) {
            params.put("notify_url", cfg.getNotifyUrl());
        }
        params.put("sign", rsa2.sign(params, cfg.getPrivateKey()));
        try {
            String body = post(cfg.getGateway(), params);
            JsonNode root = MAPPER.readTree(body).path("alipay_trade_precreate_response");
            String code = root.path("code").asText();
            if (!"10000".equals(code)) {
                log.warn("[支付宝] 预下单失败 code={} subMsg={}", code, root.path("sub_msg").asText());
                return null;
            }
            String qrCode = root.path("qr_code").asText();
            log.info("[支付宝] 预下单成功 orderNo={} qrCode={}", orderNo, qrCode);
            return StringUtils.hasText(qrCode) ? qrCode : null;
        } catch (Exception e) {
            log.warn("[支付宝] 预下单异常 orderNo={}：{}", orderNo, e.getMessage());
            return null;
        }
    }

    /** 表单 POST 到支付宝网关（precreate 这类需要同步响应的接口用） */
    private static String post(String gateway, Map<String, String> params) throws Exception {
        StringBuilder form = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (form.length() > 0) {
                form.append('&');
            }
            form.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(gateway))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(form.toString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10)).build()
                .send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return response.body();
    }

    /**
     * 支付宝原路退款（alipay.trade.refund）。
     *
     * @return 渠道退款单号（退款成功时非空），失败返回 null
     */
    public String refund(String orderNo, String refundNo, BigDecimal amount, String reason) {
        if (!isEnabled()) {
            return null;
        }
        PayProperties.Alipay cfg = payProperties.getAlipay();
        String bizContent = "{\"out_trade_no\":\"" + orderNo + "\","
                + "\"refund_amount\":\"" + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + "\","
                + "\"out_request_no\":\"" + refundNo + "\","
                + "\"refund_reason\":\"" + escape(reason) + "\"}";
        Map<String, String> params = new TreeMap<>();
        params.put("app_id", cfg.getAppId());
        params.put("method", "alipay.trade.refund");
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(TIMESTAMP));
        params.put("version", "1.0");
        params.put("biz_content", bizContent);
        params.put("sign", rsa2.sign(params, cfg.getPrivateKey()));
        try {
            String body = post(cfg.getGateway(), params);
            JsonNode root = MAPPER.readTree(body).path("alipay_trade_refund_response");
            if (!"10000".equals(root.path("code").asText())) {
                log.warn("[支付宝] 退款失败 orderNo={} code={} subMsg={}",
                        orderNo, root.path("code").asText(), root.path("sub_msg").asText());
                return null;
            }
            String tradeNo = root.path("trade_no").asText();
            log.info("[支付宝] 退款成功 orderNo={} refundNo={} tradeNo={}", orderNo, refundNo, tradeNo);
            return StringUtils.hasText(tradeNo) ? tradeNo : refundNo;
        } catch (Exception e) {
            log.warn("[支付宝] 退款异常 orderNo={}：{}", orderNo, e.getMessage());
            return null;
        }
    }

    /**
     * 查单（对账用）：返回支付宝的 trade_status，
     * WAIT_BUYER_PAY / TRADE_SUCCESS / TRADE_FINISHED / TRADE_CLOSED，失败返回 UNKNOWN。
     */
    public String queryTradeState(String orderNo) {
        if (!isEnabled()) {
            return "UNKNOWN";
        }
        PayProperties.Alipay cfg = payProperties.getAlipay();
        String bizContent = "{\"out_trade_no\":\"" + orderNo + "\"}";
        Map<String, String> params = new TreeMap<>();
        params.put("app_id", cfg.getAppId());
        params.put("method", "alipay.trade.query");
        params.put("format", "JSON");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(TIMESTAMP));
        params.put("version", "1.0");
        params.put("biz_content", bizContent);
        params.put("sign", rsa2.sign(params, cfg.getPrivateKey()));
        try {
            String body = post(cfg.getGateway(), params);
            JsonNode root = MAPPER.readTree(body).path("alipay_trade_query_response");
            if (!"10000".equals(root.path("code").asText())) {
                String subCode = root.path("sub_code").asText("");
                // 40004 / ACQ.TRADE_NOT_EXIST：用户还没扫码付款，交易在支付宝侧还没建起来 ——
                // 这属于「等待付款」，不能当已关闭（否则会被对账任务误取消）。
                if ("40004".equals(root.path("code").asText()) || subCode.contains("TRADE_NOT_EXIST")) {
                    return "WAIT_BUYER_PAY";
                }
                log.warn("[支付宝] 查单失败 orderNo={} code={} subCode={}", orderNo,
                        root.path("code").asText(), subCode);
                return "UNKNOWN";
            }
            return root.path("trade_status").asText("UNKNOWN");
        } catch (Exception e) {
            log.warn("[支付宝] 查单异常 orderNo={}：{}", orderNo, e.getMessage());
            return "UNKNOWN";
        }
    }

    private static String escape(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return text.replace("\\", "\\\\").replace("\"", "\\\"");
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
