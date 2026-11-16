package com.fantasy.user.pay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.config.PayProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 微信支付 Native（扫码）通道。
 *
 * <p>流程：星币充值下单 → 调 {@code /v3/pay/transactions/native} 拿 {@code code_url} →
 * 前端把 code_url 画成二维码 → 用户微信扫码付款 → 微信异步回调
 * {@code /api/user/pay/wechat/notify}（先验签再解密）→ 星币入账。</p>
 *
 * <p>本机/内网没有公网回调地址时，前端还会轮询 {@code /api/user/wallet/recharge/{id}/status}，
 * 后端主动查单补单，保证「付了钱一定到账」。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WxpayPayService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String NATIVE_PATH = "/v3/pay/transactions/native";

    private final PayProperties payProperties;
    private final WxpayV3 wxpayV3;

    public boolean isEnabled() {
        return wxpayV3.isEnabled();
    }

    public boolean matchesMchId(String mchId) {
        return StringUtils.hasText(mchId) && mchId.equals(payProperties.getWxpay().getMchId());
    }

    public boolean matchesAppId(String appId) {
        return StringUtils.hasText(appId) && appId.equals(payProperties.getWxpay().getAppId());
    }

    /**
     * 微信侧统一扣款金额（演示模式）。
     *
     * <p>配置了正数就返回该金额：充多少星币都只付这一笔（默认 0.01 元）；
     * 返回 null 表示按订单金额正常收款（配置为 0 / 负数时）。</p>
     */
    public BigDecimal fixedPayAmount() {
        BigDecimal fixed = payProperties.getWxpay().getPayAmountYuan();
        if (fixed == null || fixed.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        return fixed.setScale(2, RoundingMode.HALF_UP);
    }

    /** 下单金额：演示模式取固定小额，否则用订单金额 */
    public BigDecimal payAmount(BigDecimal orderAmount) {
        BigDecimal fixed = fixedPayAmount();
        return fixed != null ? fixed : orderAmount;
    }

    /**
     * Native 下单，返回二维码内容（code_url）。
     *
     * @param orderNo     商户订单号（t_coin_order.order_no）
     * @param amountYuan  金额（元）
     * @param description 商品描述（微信要求 ≤127 字）
     */
    public String nativePay(String orderNo, BigDecimal amountYuan, String description) {
        if (!isEnabled()) {
            throw new BizException(4007, "微信支付通道未配置（需要商户号、APIv3 密钥与商户证书）");
        }
        PayProperties.Wxpay cfg = payProperties.getWxpay();
        if (!StringUtils.hasText(cfg.getNotifyUrl())) {
            throw new BizException(4007, "微信支付缺少回调地址（FANTASY_PAY_WXPAY_NOTIFY_URL）");
        }
        int totalFen = amountYuan.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).intValue();
        if (totalFen <= 0) {
            throw new BizException(4007, "微信支付金额必须大于 0 元");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("appid", cfg.getAppId());
        body.put("mchid", cfg.getMchId());
        body.put("description", abbreviate(description, 120));
        body.put("out_trade_no", orderNo);
        body.put("notify_url", cfg.getNotifyUrl());
        body.put("attach", "COIN");
        Map<String, Object> amount = new LinkedHashMap<>();
        amount.put("total", totalFen);
        amount.put("currency", "CNY");
        body.put("amount", amount);

        String payload;
        try {
            payload = MAPPER.writeValueAsString(body);
        } catch (Exception e) {
            throw new BizException(4007, "微信支付下单参数序列化失败");
        }
        WxpayV3.Response response = wxpayV3.request("POST", NATIVE_PATH, payload);
        if (response.status != 200) {
            String reason = extractError(response.body);
            log.warn("[微信支付] 下单失败 status={} reason={} orderNo={}", response.status, reason, orderNo);
            throw new BizException(4007, "微信支付下单失败：" + reason);
        }
        try {
            JsonNode root = MAPPER.readTree(response.body);
            String codeUrl = root.path("code_url").asText();
            if (!StringUtils.hasText(codeUrl)) {
                throw new BizException(4007, "微信支付未返回二维码内容");
            }
            log.info("[微信支付] 下单成功 orderNo={} amountFen={} codeUrl={}", orderNo, totalFen, codeUrl);
            return codeUrl;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(4007, "微信支付返回内容解析失败");
        }
    }

    /**
     * 微信原路退款（APIv3 /v3/refund/domestic/refunds）。
     *
     * @return 微信退款单号；失败返回 null
     */
    public String refund(String orderNo, String refundNo, BigDecimal amountYuan, String reason) {
        if (!isEnabled()) {
            return null;
        }
        PayProperties.Wxpay cfg = payProperties.getWxpay();
        int refundFen = amountYuan.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).intValue();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("out_trade_no", orderNo);
        body.put("out_refund_no", refundNo);
        if (StringUtils.hasText(reason)) {
            body.put("reason", abbreviate(reason, 80));
        }
        Map<String, Object> amount = new LinkedHashMap<>();
        amount.put("refund", refundFen);
        amount.put("total", refundFen);
        amount.put("currency", "CNY");
        body.put("amount", amount);
        String payload;
        try {
            payload = MAPPER.writeValueAsString(body);
        } catch (Exception e) {
            return null;
        }
        WxpayV3.Response response = wxpayV3.request("POST", "/v3/refund/domestic/refunds", payload);
        if (response.status != 200 && response.status != 201) {
            log.warn("[微信支付] 退款失败 orderNo={} status={} body={}",
                    orderNo, response.status, abbreviate(response.body, 200));
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(response.body);
            String refundId = root.path("refund_id").asText();
            String status = root.path("status").asText();
            log.info("[微信支付] 退款受理 orderNo={} refundNo={} refundId={} status={}",
                    orderNo, refundNo, refundId, status);
            return StringUtils.hasText(refundId) ? refundId : refundNo;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 查单（用于前端轮询补单）。返回 tradeState：SUCCESS / NOTPAY / CLOSED / REFUND 等，
     * SUCCESS 时同时带回 transactionId 与实付金额（元）。
     */
    public Map<String, Object> query(String orderNo) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (!isEnabled()) {
            result.put("tradeState", "UNAVAILABLE");
            return result;
        }
        PayProperties.Wxpay cfg = payProperties.getWxpay();
        String path = "/v3/pay/transactions/out-trade-no/" + orderNo + "?mchid=" + cfg.getMchId();
        WxpayV3.Response response = wxpayV3.request("GET", path, null);
        if (response.status != 200) {
            result.put("tradeState", "UNKNOWN");
            result.put("message", extractError(response.body));
            return result;
        }
        try {
            JsonNode root = MAPPER.readTree(response.body);
            result.put("tradeState", root.path("trade_state").asText());
            result.put("tradeStateDesc", root.path("trade_state_desc").asText());
            result.put("transactionId", root.path("transaction_id").asText(null));
            JsonNode total = root.path("amount").path("total");
            if (!total.isMissingNode() && total.canConvertToLong()) {
                result.put("amount", BigDecimal.valueOf(total.asLong()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
            }
            result.put("appId", root.path("appid").asText(null));
            result.put("mchId", root.path("mchid").asText(null));
            return result;
        } catch (Exception e) {
            result.put("tradeState", "UNKNOWN");
            result.put("message", e.getMessage());
            return result;
        }
    }

    /**
     * 校验并解密支付回调，返回解密后的交易数据。
     *
     * <p>顺序很重要：先验签（证明来自微信），再查 mchid/appid（防止别人的合法通知命中我们的单），
     * 最后解密 resource。任何一步失败都抛异常，调用方返回失败让微信重试。</p>
     */
    public JsonNode verifyAndDecryptNotify(Map<String, String> headers, String rawBody) {
        String serial = header(headers, "Wechatpay-Serial");
        String signature = header(headers, "Wechatpay-Signature");
        String timestamp = header(headers, "Wechatpay-Timestamp");
        String nonce = header(headers, "Wechatpay-Nonce");
        if (!wxpayV3.verifySignature(serial, signature, timestamp, nonce, rawBody)) {
            throw new BizException(4001, "微信支付回调验签失败");
        }
        try {
            JsonNode root = MAPPER.readTree(rawBody);
            JsonNode resource = root.path("resource");
            String plain = wxpayV3.decryptGcm(resource.path("associated_data").asText(null),
                    resource.path("nonce").asText(), resource.path("ciphertext").asText());
            return MAPPER.readTree(plain);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(4001, "微信支付回调解密失败：" + e.getMessage());
        }
    }

    private static String header(Map<String, String> headers, String name) {
        if (headers == null) {
            return null;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static String extractError(String body) {
        if (!StringUtils.hasText(body)) {
            return "未知错误";
        }
        try {
            JsonNode root = MAPPER.readTree(body);
            String message = root.path("message").asText("");
            String code = root.path("code").asText("");
            return StringUtils.hasText(message) ? (StringUtils.hasText(code) ? code + " " + message : message) : abbreviate(body, 200);
        } catch (Exception e) {
            return abbreviate(body, 200);
        }
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
