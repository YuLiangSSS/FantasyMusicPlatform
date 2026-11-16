package com.fantasy.user.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.entity.CoinOrder;
import com.fantasy.user.entity.PayRefund;
import com.fantasy.user.entity.WalletTx;
import com.fantasy.user.service.RewardAccountService;
import com.fantasy.user.service.WalletService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 星币钱包（平台代币，1 元 = 100 星币）。
 *
 * <p>充值/提现都走这个 Controller：充值可选支付宝/微信（微信需要商户号，未配置会提示），
 * 提现是申请单（从签到收益账户扣减、等渠道打款，充值星币不可提现）；
 * VIP 用星币支付走 {@code /api/user/vip/orders/{id}/pay?method=COIN}。</p>
 */
@RestController
@RequestMapping("/api/user/wallet")
@RequiredArgsConstructor
public class WalletController {

    /** 允许的充值方式：缺省/非法一律拒绝（不再静默回落模拟支付） */
    private static final Set<String> PAY_METHODS = Set.of("ALIPAY", "WXPAY", "MOCK");

    private final WalletService walletService;
    private final RewardAccountService rewardAccountService;

    /** 钱包总览：余额 + 最近流水 + 最近订单 */
    @GetMapping
    public Result<Map<String, Object>> overview() {
        return Result.success(walletService.overview(UserContext.requireUserId()));
    }

    /** 流水 */
    @GetMapping("/transactions")
    public Result<List<WalletTx>> transactions(@RequestParam(defaultValue = "10") Integer limit) {
        return Result.success(walletService.transactions(UserContext.requireUserId(), limit));
    }

    /** 创建充值单 + 立即发起支付 */
    @PostMapping("/recharge")
    public Result<Map<String, Object>> recharge(@RequestBody RechargeRequest request) {
        Long userId = UserContext.requireUserId();
        // 先校验支付方式再下单：避免非法/缺省 method 留下一条永远 PENDING 的充值单
        String method = request.getMethod() == null ? "" : request.getMethod().trim().toUpperCase();
        if (!PAY_METHODS.contains(method)) {
            throw new BizException(4007, "请选择支付方式（支付宝 / 微信 / 模拟充值）");
        }
        CoinOrder order = walletService.createRecharge(userId, request.getCoins());
        return Result.success("充值单已创建", walletService.payRecharge(userId, order.getId(), method));
    }

    /** 继续支付一笔未支付的充值单 */
    @PostMapping("/recharge/{id}/pay")
    public Result<Map<String, Object>> payRecharge(@PathVariable Long id,
                                                   @RequestParam(required = false) String method) {
        return Result.success(walletService.payRecharge(UserContext.requireUserId(), id, method));
    }

    /** 充值单状态（扫码后轮询；微信单会主动查单补单，付完钱不用等异步回调） */
    @GetMapping("/recharge/{id}/status")
    public Result<Map<String, Object>> rechargeStatus(@PathVariable Long id) {
        return Result.success(walletService.rechargeStatus(UserContext.requireUserId(), id));
    }

    /** 取消一笔未支付的充值单 */
    @PostMapping("/recharge/{id}/cancel")
    public Result<Map<String, Object>> cancelRecharge(@PathVariable Long id) {
        return Result.success("订单已取消", walletService.cancelRecharge(UserContext.requireUserId(), id));
    }

    /** 沙箱演示支付（仅支付宝沙箱环境可用，用于演示付款成功链路） */
    @PostMapping("/recharge/{id}/sandbox-settle")
    public Result<Map<String, Object>> sandboxSettle(@PathVariable Long id) {
        return Result.success("演示支付成功，星币已到账", walletService.settleSandboxDemo(UserContext.requireUserId(), id));
    }
    /** 提现申请（SRS 2.12：只从签到收益账户扣减，充值星币不可提现） */
    @PostMapping("/withdraw")
    public Result<CoinOrder> withdraw(@RequestBody WithdrawRequest request) {
        return Result.success("提现申请已提交", rewardAccountService.withdraw(
                UserContext.requireUserId(), request.getCoins(), request.getChannel()));
    }

    /* ------------------------- SVC-06 退款与对账 ------------------------- */

    /** 我的充值订单（含退款状态，refundable 表示当前能不能退） */
    @GetMapping("/recharge/orders")
    public Result<List<Map<String, Object>>> rechargeOrders(@RequestParam(required = false) String status,
                                                            @RequestParam(required = false) Integer limit) {
        return Result.success(walletService.rechargeOrders(UserContext.requireUserId(), status, limit));
    }

    /** 我的退款记录 */
    @GetMapping("/refunds")
    public Result<List<PayRefund>> refunds() {
        return Result.success(walletService.refunds(UserContext.requireUserId()));
    }

    /** 申请退款（7 天内、星币未被消费的已支付充值单） */
    @PostMapping("/recharge/{id}/refund")
    public Result<Map<String, Object>> refund(@PathVariable Long id,
                                              @RequestBody(required = false) RefundRequest request) {
        String reason = request == null ? null : request.getReason();
        return Result.success("退款成功，星币已扣回、款项原路退回",
                walletService.refundRecharge(UserContext.requireUserId(), id, reason, false));
    }

    /** 管理员代退（忽略 7 天窗口，用于客服处理） */
    @PostMapping("/admin/recharge/{id}/refund")
    public Result<Map<String, Object>> adminRefund(@PathVariable Long id,
                                                   @RequestBody(required = false) RefundRequest request) {
        if (!UserContext.isAdmin()) {
            throw new BizException(403, "只有管理员可以代用户退款");
        }
        Long orderUserId = request == null ? null : request.getUserId();
        if (orderUserId == null) {
            throw new BizException(400, "缺少 userId");
        }
        String reason = request == null ? null : request.getReason();
        return Result.success("代退款成功",
                walletService.refundRecharge(orderUserId, id, reason, true));
    }

    /** 手动触发一次对账（管理员；定时任务每 5 分钟自动跑） */
    @PostMapping("/admin/reconcile")
    public Result<Map<String, Object>> reconcile() {
        if (!UserContext.isAdmin()) {
            throw new BizException(403, "只有管理员可以触发对账");
        }
        return Result.success("对账完成", walletService.reconcilePending(100));
    }

    @Data
    public static class RechargeRequest {
        /** 充值星币数（1 元 = 100 星币） */
        private long coins;
        /** ALIPAY / WXPAY / MOCK */
        private String method;
    }

    @Data
    public static class RefundRequest {
        private String reason;
        /** 管理员代退时需要指定订单所属用户 */
        private Long userId;
    }

    @Data
    public static class WithdrawRequest {
        private long coins;
        /** ALIPAY / WXPAY */
        private String channel;
    }
}
