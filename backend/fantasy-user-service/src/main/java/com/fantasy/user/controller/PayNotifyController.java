package com.fantasy.user.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fantasy.user.pay.AlipayPayService;
import com.fantasy.user.pay.WxpayPayService;
import com.fantasy.user.service.VipService;
import com.fantasy.user.service.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * 支付回调（网关白名单放行，不校验登录态：调用方是支付宝/微信服务器）。
 *
 * <p>注意：本服务的 Controller 都是**带 /api 前缀**的完整路径（网关不做 StripPrefix，
 * 直接把 {@code /api/user/**} 转发过来），所以这里必须写 {@code /api/user/pay}，
 * 少写 /api 就会变成 404「接口不存在」——支付宝回调会一直重试但订单永远不会变已支付。</p>
 *
 * <p>支付宝要求的响应是纯文本 {@code success}；微信 APIv3 要求 HTTP 200 +
 * {@code {"code":"SUCCESS"}}，返回其他内容都会触发重试。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/user/pay")
@RequiredArgsConstructor
public class PayNotifyController {

    /** 支付宝异步通知里表示支付成功的两种状态 */
    private static final String TRADE_SUCCESS = "TRADE_SUCCESS";
    private static final String TRADE_FINISHED = "TRADE_FINISHED";

    private final AlipayPayService alipayPayService;
    private final WxpayPayService wxpayPayService;
    private final VipService vipService;
    private final WalletService walletService;

    @PostMapping("/alipay/notify")
    public String alipayNotify(@RequestParam Map<String, String> params) {
        String outTradeNo = params.get("out_trade_no");
        String tradeStatus = params.get("trade_status");
        String tradeNo = params.get("trade_no");
        log.info("[支付宝回调] outTradeNo={} tradeStatus={} tradeNo={}", outTradeNo, tradeStatus, tradeNo);

        if (!alipayPayService.verifyNotify(params)) {
            log.warn("[支付宝回调] 验签失败，已忽略 outTradeNo={}", outTradeNo);
            return "failure";
        }
        // 验签只证明「通知来自支付宝」，还必须确认是发给本应用的（app_id 一致），
        // 否则别人用自己商户号发起的合法通知也能命中我们的订单号
        if (!alipayPayService.matchesAppId(params.get("app_id"))) {
            log.warn("[支付宝回调] app_id 不匹配，已忽略 outTradeNo={} appId={}", outTradeNo, params.get("app_id"));
            return "failure";
        }
        if (!TRADE_SUCCESS.equals(tradeStatus) && !TRADE_FINISHED.equals(tradeStatus)) {
            // 非成功状态（如 WAIT_BUYER_PAY / TRADE_CLOSED）只记录，不改订单
            return "success";
        }
        BigDecimal amount;
        try {
            amount = new BigDecimal(params.getOrDefault("total_amount", "0"));
        } catch (NumberFormatException e) {
            log.warn("[支付宝回调] 金额格式异常：{}", params.get("total_amount"));
            return "failure";
        }
        // 订单号前缀区分业务：COIN=星币充值，VIP=会员订单
        boolean applied;
        if (outTradeNo != null && outTradeNo.startsWith("COIN")) {
            applied = walletService.settleRecharge(outTradeNo, tradeNo, amount);
        } else {
            applied = vipService.markPaidByAlipay(outTradeNo, tradeNo, amount);
        }
        return applied ? "success" : "failure";
    }

    /**
     * 微信支付 APIv3 回调（Native 扫码）。
     *
     * <p>微信要求：成功必须返回 HTTP 200 + {@code {"code":"SUCCESS"}}，否则会按策略重试。
     * 报文是 JSON，签名在请求头里，交易数据在 {@code resource} 用 APIv3 密钥加密。</p>
     */
    @PostMapping("/wechat/notify")
    public ResponseEntity<Map<String, String>> wechatNotify(@RequestHeader Map<String, String> headers,
                                                           @RequestBody(required = false) String body) {
        if (!StringUtils.hasText(body)) {
            log.warn("[微信回调] 空报文");
            return wechatFail("空报文");
        }
        JsonNode payload;
        try {
            payload = wxpayPayService.verifyAndDecryptNotify(headers, body);
        } catch (Exception e) {
            log.warn("[微信回调] 验签或解密失败：{}", e.getMessage());
            return wechatFail("验签失败");
        }
        String eventType = payload.path("event_type").asText();
        String tradeState = payload.path("trade_state").asText();
        String outTradeNo = payload.path("out_trade_no").asText(null);
        String transactionId = payload.path("transaction_id").asText(null);
        String mchId = payload.path("mchid").asText(null);
        String appId = payload.path("appid").asText(null);
        log.info("[微信回调] event={} tradeState={} outTradeNo={} transactionId={}",
                eventType, tradeState, outTradeNo, transactionId);

        if (!wxpayPayService.matchesMchId(mchId) || !wxpayPayService.matchesAppId(appId)) {
            log.warn("[微信回调] 商户号/AppID 不匹配，已忽略 outTradeNo={} mchId={} appId={}", outTradeNo, mchId, appId);
            return wechatFail("商户号不匹配");
        }
        if (!"SUCCESS".equalsIgnoreCase(tradeState)) {
            // 非成功状态（如用户取消）只记录，不改订单
            return wechatOk();
        }
        // 用订单总金额 total 校验（与下单金额同口径）；payer_total 是用户实付，
        // 用了立减金时会比 total 小，拿它校验会把正常支付误判成金额不匹配
        JsonNode amountNode = payload.path("amount");
        long amountFen = amountNode.path("total").asLong(amountNode.path("payer_total").asLong(0));
        BigDecimal amount = BigDecimal.valueOf(amountFen)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (!StringUtils.hasText(outTradeNo) || !outTradeNo.startsWith("COIN")) {
            log.warn("[微信回调] 非星币充值单，忽略 outTradeNo={}", outTradeNo);
            return wechatOk();
        }
        boolean applied = walletService.settleRecharge(outTradeNo, transactionId, amount, "WXPAY");
        if (!applied) {
            log.warn("[微信回调] 入账失败（金额不匹配或订单异常）outTradeNo={} amount={}", outTradeNo, amount);
            return wechatFail("入账失败");
        }
        return wechatOk();
    }

    private static ResponseEntity<Map<String, String>> wechatOk() {
        return ResponseEntity.ok(Map.of("code", "SUCCESS", "message", "成功"));
    }

    private static ResponseEntity<Map<String, String>> wechatFail(String message) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("code", "FAIL", "message", message));
    }
}
