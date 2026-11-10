package com.fantasy.user.service;

import com.fantasy.user.entity.CoinOrder;
import com.fantasy.user.entity.WalletTx;

import java.util.List;
import java.util.Map;

/**
 * 星币（平台代币）钱包。
 *
 * <p>固定汇率：<b>1 元 = 100 星币</b>，充值和提现都按这个比例。</p>
 */
public interface WalletService {

    /** 每 1 元兑换的星币数 */
    long COINS_PER_YUAN = 100;

    /** 余额（星币） */
    long balance(Long userId);

    /** 钱包总览：余额 + 最近流水 + 最近充值/提现单 */
    Map<String, Object> overview(Long userId);

    /** 最近流水 */
    List<WalletTx> transactions(Long userId, Integer limit);

    /** 创建充值单（PENDING，等支付） */
    CoinOrder createRecharge(Long userId, long coins);

    /**
     * 发起充值支付：method=ALIPAY 返回二维码/链接；method=WXPAY 返回微信 Native code_url；
     * method=MOCK 直接到账（仅非 prod）。
     * <p>method 缺省或非法一律拒绝，避免「不传支付方式」被当成模拟支付免费到账。</p>
     */
    Map<String, Object> payRecharge(Long userId, Long orderId, String method);

    /** 充值单状态（前端扫码轮询；微信单会顺手主动查单补单） */
    Map<String, Object> rechargeStatus(Long userId, Long orderId);

    /** 取消一笔未支付的充值单（用户主动放弃，或页面上的「取消」按钮） */
    Map<String, Object> cancelRecharge(Long userId, Long orderId);

    /**
     * 沙箱演示：把一笔待支付的支付宝沙箱订单直接置为已支付并入账。
     *
     * <p>只在支付宝网关是沙箱（alipaydev）时允许，用于演示「支付成功 → 星币到账」，
     * 生产环境（真实商户）调用会直接报错，不存在绕过真实支付的风险。</p>
     */
    Map<String, Object> settleSandboxDemo(Long userId, Long orderId);

    /**
     * 支付宝回调：给充值单加星币（幂等）。
     *
     * @param amount 支付宝通知里的实付金额（元），非空时必须与订单金额一致
     */
    boolean settleRecharge(String orderNo, String tradeNo, java.math.BigDecimal amount);

    /**
     * 支付回调统一入账（幂等）：channel 决定流水里记的支付渠道（ALIPAY / WXPAY）。
     *
     * @param amount 第三方通知里的实付金额（元），必须与订单金额一致
     */
    boolean settleRecharge(String orderNo, String tradeNo, java.math.BigDecimal amount, String channel);

    /** 提现申请：立即扣星币，生成提现单（人工/后续运营打款） */
    CoinOrder withdraw(Long userId, long coins, String channel);

    /** 消费星币（例如用星币购买 VIP），余额不足返回 false */
    boolean spend(Long userId, long coins, String bizNo, String remark);

    /** 发放星币奖励（每日签到等），写 REWARD 流水 */
    void earn(Long userId, long coins, String bizNo, String remark);

    /**
     * 充值单退款（SVC-06 pay_refund）：扣回星币 → 渠道原路退款 → 记退款单。
     *
     * @param admin true = 管理员代退（忽略 7 天限制，仍要求星币余额足够）
     */
    Map<String, Object> refundRecharge(Long userId, Long orderId, String reason, boolean admin);

    /** 我的充值订单（含退款状态），status 为空表示全部 */
    List<Map<String, Object>> rechargeOrders(Long userId, String status, Integer limit);

    /** 我的退款记录 */
    List<com.fantasy.user.entity.PayRefund> refunds(Long userId);

    /**
     * 对账/补单：扫一遍待支付充值单，向渠道查单，成功则入账、关闭则取消。
     *
     * @return 统计 {checked, paid, closed, pending}
     */
    Map<String, Object> reconcilePending(Integer limit);
}
