package com.fantasy.user.controller;

import com.fantasy.user.pay.AlipayPayService;
import com.fantasy.user.service.VipService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 支付回调（网关白名单放行，不校验登录态：调用方是支付宝/微信服务器）。
 *
 * <p>支付宝要求的响应是纯文本 {@code success}，返回其他内容会触发它重试。</p>
 */
@Slf4j
@RestController
@RequestMapping("/pay")
@RequiredArgsConstructor
public class PayNotifyController {

    /** 支付宝异步通知里表示支付成功的两种状态 */
    private static final String TRADE_SUCCESS = "TRADE_SUCCESS";
    private static final String TRADE_FINISHED = "TRADE_FINISHED";

    private final AlipayPayService alipayPayService;
    private final VipService vipService;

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
        boolean applied = vipService.markPaidByAlipay(outTradeNo, tradeNo, amount);
        return applied ? "success" : "failure";
    }
}
