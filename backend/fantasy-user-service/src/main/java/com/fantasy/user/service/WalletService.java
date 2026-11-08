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
     * 发起充值支付：method=ALIPAY 返回二维码/链接；method=MOCK 直接到账（仅非 prod）。
     * <p>method 缺省或非法一律拒绝，避免「不传支付方式」被当成模拟支付免费到账。</p>
     */
    Map<String, Object> payRecharge(Long userId, Long orderId, String method);

    /**
     * 支付宝回调：给充值单加星币（幂等）。
     *
     * @param amount 支付宝通知里的实付金额（元），非空时必须与订单金额一致
     */
    boolean settleRecharge(String orderNo, String tradeNo, java.math.BigDecimal amount);

    /** 提现申请：立即扣星币，生成提现单（人工/后续运营打款） */
    CoinOrder withdraw(Long userId, long coins, String channel);

    /** 消费星币（例如用星币购买 VIP），余额不足返回 false */
    boolean spend(Long userId, long coins, String bizNo, String remark);

    /** 发放星币奖励（每日签到等），写 REWARD 流水 */
    void earn(Long userId, long coins, String bizNo, String remark);
}
