package com.fantasy.user.job;

import com.fantasy.user.service.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 交易对账定时任务（SVC-06「退款与对账」中的对账）。
 *
 * <p>每 5 分钟扫一遍「待支付」的星币充值单，向微信/支付宝查单：</p>
 * <ul>
 *   <li>渠道已成功但回调丢了 → 直接入账（补单）；</li>
 *   <li>渠道已关闭 / 超过 2 小时仍未支付 → 本地取消（关单）；</li>
 *   <li>其余保持待支付，等用户继续扫码。</li>
 * </ul>
 * <p>这样即使微信/支付宝的异步通知没到（本机无公网、网关抖动、回调被防火墙挡），
 * 用户付了钱也一定会到账，演示时不会出现「钱付了星币没到」。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TradeReconcileJob {

    private final WalletService walletService;

    /** 是否开启（默认 true；排查问题时可临时关掉） */
    @Value("${fantasy.pay.reconcile-enabled:true}")
    private boolean enabled;

    /** 默认每 5 分钟一次，首次启动延迟 1 分钟 */
    @Scheduled(initialDelayString = "${fantasy.pay.reconcile-initial-delay-ms:60000}",
            fixedDelayString = "${fantasy.pay.reconcile-interval-ms:300000}")
    public void scheduledReconcile() {
        if (!enabled) {
            return;
        }
        try {
            Map<String, Object> result = walletService.reconcilePending(50);
            int checked = ((Number) result.getOrDefault("checked", 0)).intValue();
            if (checked > 0) {
                log.info("[交易对账] 定时任务结果：{}", result);
            }
        } catch (Exception e) {
            log.warn("[交易对账] 定时任务异常：{}", e.getMessage());
        }
    }
}
