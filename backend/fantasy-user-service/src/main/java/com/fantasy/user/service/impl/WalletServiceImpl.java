package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.config.PayProperties;
import com.fantasy.user.entity.CoinOrder;
import com.fantasy.user.entity.PayRefund;
import com.fantasy.user.entity.Wallet;
import com.fantasy.user.entity.WalletTx;
import com.fantasy.user.mapper.CoinOrderMapper;
import com.fantasy.user.mapper.PayRefundMapper;
import com.fantasy.user.mapper.WalletMapper;
import com.fantasy.user.mapper.WalletTxMapper;
import com.fantasy.user.pay.AlipayPayService;
import com.fantasy.user.pay.WxpayPayService;
import com.fantasy.user.service.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
@RequiredArgsConstructor
public class WalletServiceImpl implements WalletService {

    private static final String TYPE_RECHARGE = "RECHARGE";
    private static final String TYPE_WITHDRAW = "WITHDRAW";
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_PAID = "PAID";
    private static final String STATUS_CANCELLED = "CANCELLED";
    private static final String METHOD_MOCK = "MOCK";
    private static final String METHOD_ALIPAY = "ALIPAY";
    private static final String METHOD_WXPAY = "WXPAY";
    private static final String PREFIX_RECHARGE = "COIN";
    private static final String PREFIX_WITHDRAW = "WD";

    private static final int CODE_BALANCE_NOT_ENOUGH = 4008;
    private static final int CODE_COIN_INVALID = 4009;
    private static final int CODE_ORDER_NOT_FOUND = 4002;
    private static final int CODE_ORDER_STATUS = 4005;
    private static final int CODE_PAY_CHANNEL = 4007;

    /** 单笔充值上限 100 万星币（= 1 万元），避免误操作 */
    private static final long MAX_RECHARGE_COINS = 1_000_000L;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    private final WalletMapper walletMapper;
    private final WalletTxMapper walletTxMapper;
    private final CoinOrderMapper coinOrderMapper;
    private final com.fantasy.user.service.RechargePromotionService rechargePromotionService;
    private final PayRefundMapper payRefundMapper;
    private final AlipayPayService alipayPayService;
    private final WxpayPayService wxpayPayService;
    private final PayProperties payProperties;
    private final Environment environment;

    /** 模拟充值开关：prod 下一律关闭，避免线上用「模拟支付」免费刷币 */
    @Value("${fantasy.pay.mock-enabled:true}")
    private boolean mockEnabledConfig;

    @Override
    public long balance(Long userId) {
        ensureWallet(userId);
        Wallet wallet = walletMapper.selectById(userId);
        return wallet == null || wallet.getBalance() == null ? 0L : wallet.getBalance();
    }

    @Override
    public Map<String, Object> overview(Long userId) {
        ensureWallet(userId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("balance", balance(userId));
        data.put("coinsPerYuan", COINS_PER_YUAN);
        data.put("transactions", transactions(userId, 10));
        data.put("orders", coinOrderMapper.selectList(new LambdaQueryWrapper<CoinOrder>()
                .eq(CoinOrder::getUserId, userId)
                .orderByDesc(CoinOrder::getId)
                .last("limit 5")));
        return data;
    }

    @Override
    public List<WalletTx> transactions(Long userId, Integer limit) {
        int size = limit == null || limit < 1 ? 10 : Math.min(limit, 50);
        return walletTxMapper.selectList(new LambdaQueryWrapper<WalletTx>()
                .eq(WalletTx::getUserId, userId)
                .orderByDesc(WalletTx::getId)
                .last("limit " + size));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CoinOrder createRecharge(Long userId, long coins) {
        if (coins <= 0 || coins > MAX_RECHARGE_COINS) {
            throw new BizException(CODE_COIN_INVALID, "充值星币数量不合法（1 ~ " + MAX_RECHARGE_COINS + "）");
        }
        CoinOrder order = new CoinOrder();
        order.setOrderNo(PREFIX_RECHARGE + LocalDateTime.now().format(TIME_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000)));
        order.setUserId(userId);
        order.setType(TYPE_RECHARGE);
        order.setCoins(coins);
        order.setAmount(coinsToYuan(coins));
        order.setStatus(STATUS_PENDING);
        coinOrderMapper.insert(order);
        log.info("[星币充值下单] userId={} orderNo={} coins={} amount={}", userId, order.getOrderNo(), coins, order.getAmount());
        return order;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> payRecharge(Long userId, Long orderId, String method) {
        CoinOrder order = coinOrderMapper.selectById(orderId);
        if (order == null || !userId.equals(order.getUserId())) {
            throw new BizException(CODE_ORDER_NOT_FOUND, "充值订单不存在");
        }
        if (!STATUS_PENDING.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_STATUS, "订单已支付或已取消");
        }
        String channel = normalize(method);
        if (channel == null) {
            throw new BizException(CODE_PAY_CHANNEL, "请选择支付方式（支付宝 / 微信 / 模拟充值）");
        }
        if (METHOD_MOCK.equals(channel) && !mockEnabled()) {
            throw new BizException(CODE_PAY_CHANNEL, "模拟充值通道仅用于本地演示，当前环境已关闭，请使用支付宝或微信支付");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", order.getId());
        result.put("orderNo", order.getOrderNo());
        result.put("coins", order.getCoins());
        result.put("amount", order.getAmount());

        // 把渠道落库：待支付单也要知道走的是哪个通道，否则前端轮询/定时对账无法按渠道查单补单
        CoinOrder channelUpdate = new CoinOrder();
        channelUpdate.setId(order.getId());
        channelUpdate.setChannel(channel);
        coinOrderMapper.updateById(channelUpdate);
        order.setChannel(channel);

        if (METHOD_MOCK.equals(channel)) {
            // 演示通道：直接到账
            settleRechargeInternal(order, null, METHOD_MOCK);
            result.put("payMethod", METHOD_MOCK);
            result.put("status", STATUS_PAID);
            return result;
        }
        if (METHOD_WXPAY.equals(channel)) {
            if (!wxpayPayService.isEnabled()) {
                throw new BizException(CODE_PAY_CHANNEL,
                        "微信支付未配置（需要商户号、APIv3 密钥与商户证书），请先用支付宝或模拟充值");
            }
            String wxSubject = "幻乐星币充值 " + order.getCoins() + " 星币";
            String codeUrl = wxpayPayService.nativePay(order.getOrderNo(), order.getAmount(), wxSubject);
            result.put("payMethod", METHOD_WXPAY);
            result.put("status", STATUS_PENDING);
            result.put("qrCode", codeUrl);
            result.put("qrMode", "NATIVE_WX");
            result.put("payUrl", null);
            return result;
        }
        if (!alipayPayService.isEnabled()) {
            throw new BizException(CODE_PAY_CHANNEL, "支付宝通道未配置，请先用模拟充值");
        }
        String subject = "幻乐星币充值 " + order.getCoins();
        String payUrl = alipayPayService.buildPayUrl(order.getOrderNo(), order.getAmount(), subject);
        // 沙箱环境不要混用当面付：precreate 的 qr.alipay.com 码在沙箱里常扫不动，
        // 且和电脑网站支付同单号会让收银台报「订单无效」；直接给收银台链接更可靠
        String qrCode = alipayPayService.isSandbox() ? null
                : alipayPayService.precreate(order.getOrderNo(), order.getAmount(), subject);
        boolean nativeQr = qrCode != null;
        result.put("payMethod", METHOD_ALIPAY);
        result.put("status", STATUS_PENDING);
        result.put("payUrl", payUrl);
        result.put("qrCode", nativeQr ? qrCode : payUrl);
        result.put("qrMode", nativeQr ? "NATIVE" : "PAGE_URL");
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean settleRecharge(String orderNo, String tradeNo, BigDecimal amount) {
        return settleRecharge(orderNo, tradeNo, amount, METHOD_ALIPAY);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean settleRecharge(String orderNo, String tradeNo, BigDecimal amount, String channel) {
        CoinOrder order = coinOrderMapper.selectOne(new LambdaQueryWrapper<CoinOrder>()
                .eq(CoinOrder::getOrderNo, orderNo));
        if (order == null) {
            log.warn("[星币充值回调] 找不到订单 orderNo={}", orderNo);
            return false;
        }
        if (!TYPE_RECHARGE.equals(order.getType())) {
            return false;
        }
        // 金额必须与订单一致：否则用 0.01 元的小额通知换整笔星币
        if (amount == null || order.getAmount() == null || order.getAmount().compareTo(amount) != 0) {
            log.warn("[星币充值回调] 金额不匹配，已拒绝 orderNo={} 订单金额={} 通知金额={}",
                    orderNo, order.getAmount(), amount);
            return false;
        }
        if (STATUS_PAID.equals(order.getStatus())) {
            return true;
        }
        return settleRechargeInternal(order, tradeNo, StringUtils.hasText(channel) ? channel : METHOD_ALIPAY);
    }

    /**
     * 取消未支付的充值单：只把本地订单置为已取消，不影响已经付掉的单。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cancelRecharge(Long userId, Long orderId) {
        CoinOrder order = coinOrderMapper.selectById(orderId);
        if (order == null || !userId.equals(order.getUserId()) || !TYPE_RECHARGE.equals(order.getType())) {
            throw new BizException(CODE_ORDER_NOT_FOUND, "充值订单不存在");
        }
        if (!STATUS_PENDING.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_STATUS, "只有待支付的订单可以取消");
        }
        CoinOrder update = new CoinOrder();
        update.setId(order.getId());
        update.setStatus(STATUS_CANCELLED);
        coinOrderMapper.updateById(update);
        log.info("[充值单取消] userId={} orderNo={}", userId, order.getOrderNo());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderId", order.getId());
        data.put("orderNo", order.getOrderNo());
        data.put("status", STATUS_CANCELLED);
        return data;
    }

    /**
     * 沙箱演示支付：仅当支付宝网关是沙箱时可用。
     *
     * <p>沙箱收银台的「支付密码」经常拿不到/不稳定，演示时用它把「付款成功 → 星币到账」跑通。
     * 生产环境网关不是沙箱，这里会直接抛错，不会出现「免支付白拿星币」的口子。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> settleSandboxDemo(Long userId, Long orderId) {
        if (!alipayPayService.isSandbox()) {
            throw new BizException(CODE_PAY_CHANNEL, "当前不是支付宝沙箱环境，不能使用演示支付");
        }
        CoinOrder order = coinOrderMapper.selectById(orderId);
        if (order == null || !userId.equals(order.getUserId()) || !TYPE_RECHARGE.equals(order.getType())) {
            throw new BizException(CODE_ORDER_NOT_FOUND, "充值订单不存在");
        }
        if (!STATUS_PENDING.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_STATUS, "只有待支付的订单可以做演示支付");
        }
        boolean ok = settleRechargeInternal(order, "SANDBOX-DEMO-" + order.getOrderNo(), METHOD_ALIPAY);
        Map<String, Object> data = new LinkedHashMap<>();
        CoinOrder latest = coinOrderMapper.selectById(orderId);
        data.put("orderId", order.getId());
        data.put("orderNo", order.getOrderNo());
        data.put("status", latest == null ? STATUS_PAID : latest.getStatus());
        data.put("coins", order.getCoins());
        data.put("balance", balance(userId));
        data.put("settled", ok);
        log.info("[沙箱演示支付] userId={} orderNo={} coins={}", userId, order.getOrderNo(), order.getCoins());
        return data;
    }

    /**
     * 充值单状态（前端扫码后轮询）。
     *
     * <p>本机/内网没有公网回调地址时，微信的异步通知到不了，这里主动查单补单：
     * PENDING 的微信单会调一次 {@code /v3/pay/transactions/out-trade-no/{no}}，
     * 查到 SUCCESS 就立刻入账，保证「付了钱一定到账」。</p>
     */
    @Override
    public Map<String, Object> rechargeStatus(Long userId, Long orderId) {
        CoinOrder order = coinOrderMapper.selectById(orderId);
        if (order == null || !userId.equals(order.getUserId()) || !TYPE_RECHARGE.equals(order.getType())) {
            throw new BizException(CODE_ORDER_NOT_FOUND, "充值订单不存在");
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderId", order.getId());
        data.put("orderNo", order.getOrderNo());
        data.put("status", order.getStatus());
        data.put("coins", order.getCoins());
        if (!STATUS_PENDING.equals(order.getStatus())) {
            data.put("balance", balance(userId));
            return data;
        }
        // 按订单渠道查单补单：微信查 APIv3、支付宝查 trade.query，付完钱立刻入账
        String payChannel = StringUtils.hasText(order.getChannel()) ? order.getChannel() : METHOD_WXPAY;
        if (METHOD_ALIPAY.equals(payChannel) && alipayPayService.isEnabled()) {
            String tradeState = alipayPayService.queryTradeState(order.getOrderNo());
            data.put("tradeState", tradeState);
            if ("TRADE_SUCCESS".equals(tradeState) || "TRADE_FINISHED".equals(tradeState)) {
                if (settleRecharge(order.getOrderNo(), null, order.getAmount(), METHOD_ALIPAY)) {
                    CoinOrder latest = coinOrderMapper.selectById(orderId);
                    data.put("status", latest == null ? STATUS_PAID : latest.getStatus());
                    data.put("balance", balance(userId));
                    log.info("[星币充值补单] 支付宝轮询查到已支付并完成入账 orderNo={}", order.getOrderNo());
                }
            }
            return data;
        }
        if (!wxpayPayService.isEnabled()) {
            return data;
        }
        Map<String, Object> query = wxpayPayService.query(order.getOrderNo());
        String tradeState = String.valueOf(query.getOrDefault("tradeState", "UNKNOWN"));
        data.put("tradeState", tradeState);
        if ("SUCCESS".equals(tradeState)) {
            Object amount = query.get("amount");
            BigDecimal paid = amount instanceof BigDecimal ? (BigDecimal) amount : order.getAmount();
            String transactionId = query.get("transactionId") == null ? null : String.valueOf(query.get("transactionId"));
            if (settleRecharge(order.getOrderNo(), transactionId, paid, METHOD_WXPAY)) {
                CoinOrder latest = coinOrderMapper.selectById(orderId);
                data.put("status", latest == null ? STATUS_PAID : latest.getStatus());
                data.put("balance", balance(userId));
                log.info("[星币充值补单] 轮询查到已支付并完成入账 orderNo={}", order.getOrderNo());
            }
        }
        return data;
    }

    private boolean settleRechargeInternal(CoinOrder order, String tradeNo, String channel) {
        int updated = coinOrderMapper.update(null, new LambdaUpdateWrapper<CoinOrder>()
                .eq(CoinOrder::getId, order.getId())
                .eq(CoinOrder::getStatus, STATUS_PENDING)
                .set(CoinOrder::getStatus, STATUS_PAID)
                .set(CoinOrder::getChannel, channel)
                .set(CoinOrder::getTradeNo, tradeNo)
                .set(CoinOrder::getPayTime, LocalDateTime.now()));
        if (updated == 0) {
            return true;
        }
        ensureWallet(order.getUserId());
        if (walletMapper.addBalance(order.getUserId(), order.getCoins()) == 0) {
            log.error("[星币充值] 加余额失败 orderNo={}", order.getOrderNo());
            return false;
        }
        long after = balance(order.getUserId());
        writeTx(order.getUserId(), "RECHARGE", order.getCoins(), after, order.getOrderNo(),
                "充值 " + order.getCoins() + " 星币");
        // SRS VIP-01：按当前生效活动加赠星币（单独一条流水，便于对账；赠送失败不影响充值到账）
        try {
            var promotion = rechargePromotionService.match(order.getCoins());
            if (promotion != null && promotion.getBonusCoins() != null && promotion.getBonusCoins() > 0) {
                int bonus = promotion.getBonusCoins();
                if (walletMapper.addBalance(order.getUserId(), bonus) > 0) {
                    long afterBonus = balance(order.getUserId());
                    writeTx(order.getUserId(), "RECHARGE_BONUS", bonus, afterBonus, order.getOrderNo(),
                            "充值赠送：" + promotion.getName() + " +" + bonus + " 星币");
                    log.info("[星币充值赠送] userId={} orderNo={} promotion={} bonus={}",
                            order.getUserId(), order.getOrderNo(), promotion.getName(), bonus);
                }
            }
        } catch (Exception e) {
            log.warn("[星币充值赠送] 失败 orderNo={}：{}", order.getOrderNo(), e.getMessage());
        }
        log.info("[星币充值成功] userId={} orderNo={} coins={} channel={}",
                order.getUserId(), order.getOrderNo(), order.getCoins(), channel);
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CoinOrder withdraw(Long userId, long coins, String channel) {
        if (coins <= 0) {
            throw new BizException(CODE_COIN_INVALID, "提现星币数量不合法");
        }
        String payChannel = normalizeChannel(channel);
        if (payChannel == null) {
            throw new BizException(CODE_PAY_CHANNEL, "提现渠道只能是支付宝或微信");
        }
        ensureWallet(userId);
        if (balance(userId) < coins) {
            throw new BizException(CODE_BALANCE_NOT_ENOUGH, "星币余额不足");
        }
        // 先扣币（原子、防并发），再建提现单；扣失败说明余额被别的请求花掉了
        if (walletMapper.addBalance(userId, -coins) == 0) {
            throw new BizException(CODE_BALANCE_NOT_ENOUGH, "星币余额不足");
        }
        long after = balance(userId);
        CoinOrder order = new CoinOrder();
        order.setOrderNo(PREFIX_WITHDRAW + LocalDateTime.now().format(TIME_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000)));
        order.setUserId(userId);
        order.setType(TYPE_WITHDRAW);
        order.setCoins(coins);
        order.setAmount(coinsToYuan(coins));
        // 提现单初始为 PENDING：等运营按所选渠道打款后置 PAID
        order.setStatus(STATUS_PENDING);
        order.setChannel(payChannel);
        coinOrderMapper.insert(order);
        writeTx(userId, "WITHDRAW", -coins, after, order.getOrderNo(),
                "提现到" + (METHOD_WXPAY.equals(payChannel) ? "微信" : "支付宝"));
        log.info("[星币提现申请] userId={} orderNo={} coins={} channel={}",
                userId, order.getOrderNo(), coins, order.getChannel());
        return order;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean spend(Long userId, long coins, String bizNo, String remark) {
        if (coins <= 0) {
            return true;
        }
        // 幂等：同一业务流水号重复扣费直接视为成功（Feign 超时重试、重复提交）
        if (alreadyApplied(userId, bizNo, "SPEND")) {
            log.info("[星币消费] 重复请求已忽略 userId={} bizNo={}", userId, bizNo);
            return true;
        }
        ensureWallet(userId);
        if (walletMapper.addBalance(userId, -coins) == 0) {
            return false;
        }
        long after = balance(userId);
        writeTx(userId, "SPEND", -coins, after, bizNo, remark);
        log.info("[星币消费] userId={} coins={} bizNo={} 余额={}", userId, coins, bizNo, after);
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void earn(Long userId, long coins, String bizNo, String remark) {
        if (coins <= 0) {
            return;
        }
        // 幂等：同一业务流水号只入账一次（推广驳回退款、签到、分成重试都靠它兜底）
        if (alreadyApplied(userId, bizNo, "REWARD")) {
            log.info("[星币奖励] 重复请求已忽略 userId={} bizNo={}", userId, bizNo);
            return;
        }
        ensureWallet(userId);
        walletMapper.addBalance(userId, coins);
        long after = balance(userId);
        writeTx(userId, "REWARD", coins, after, bizNo, remark);
        log.info("[星币奖励] userId={} coins={} bizNo={} 余额={}", userId, coins, bizNo, after);
    }

    /* ------------------------------------------------------------------ */
    /* SVC-06 退款与对账 */
    /* ------------------------------------------------------------------ */

    private static final String STATUS_REFUNDED = "REFUNDED";
    private static final String REFUND_PREFIX = "RF";
    /** 自助退款窗口：7 天 */
    private static final int SELF_REFUND_DAYS = 7;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> refundRecharge(Long userId, Long orderId, String reason, boolean admin) {
        CoinOrder order = coinOrderMapper.selectById(orderId);
        if (order == null || !userId.equals(order.getUserId()) || !TYPE_RECHARGE.equals(order.getType())) {
            throw new BizException(CODE_ORDER_NOT_FOUND, "充值订单不存在");
        }
        if (!STATUS_PAID.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_STATUS, "只有已支付的充值单可以退款");
        }
        if (!admin && order.getPayTime() != null
                && order.getPayTime().isBefore(LocalDateTime.now().minusDays(SELF_REFUND_DAYS))) {
            throw new BizException(CODE_ORDER_STATUS, "已超过 " + SELF_REFUND_DAYS + " 天，请联系客服处理");
        }
        String channel = StringUtils.hasText(order.getChannel()) ? order.getChannel() : METHOD_MOCK;
        // 同一订单只允许成功退款一次
        Long done = payRefundMapper.selectCount(new LambdaQueryWrapper<PayRefund>()
                .eq(PayRefund::getOrderNo, order.getOrderNo())
                .eq(PayRefund::getStatus, PayRefund.STATUS_SUCCESS));
        if (done != null && done > 0) {
            throw new BizException(CODE_ORDER_STATUS, "该订单已经退过款了");
        }
        // 星币已经花掉就不允许原路退款（避免退钱又留币）
        if (balance(userId) < order.getCoins()) {
            throw new BizException(CODE_BALANCE_NOT_ENOUGH, "星币已被消费，无法原路退款（剩余 "
                    + balance(userId) + "，需要 " + order.getCoins() + "）");
        }

        PayRefund refund = new PayRefund();
        refund.setRefundNo(REFUND_PREFIX + LocalDateTime.now().format(TIME_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000)));
        refund.setOrderNo(order.getOrderNo());
        refund.setUserId(userId);
        refund.setChannel(channel);
        refund.setAmount(order.getAmount());
        refund.setCoins(order.getCoins());
        refund.setReason(StringUtils.hasText(reason) ? reason.trim() : "用户申请退款");
        refund.setStatus(PayRefund.STATUS_PENDING);
        refund.setOperatorId(userId);
        refund.setAdminRefund(admin ? 1 : 0);
        payRefundMapper.insert(refund);

        // 1) 先把星币扣回（幂等：退款单号作为流水号）
        ensureWallet(userId);
        if (!alreadyApplied(userId, refund.getRefundNo(), "REFUND")) {
            if (walletMapper.addBalance(userId, -order.getCoins()) == 0) {
                failRefund(refund, "扣回星币失败");
                throw new BizException(CODE_BALANCE_NOT_ENOUGH, "星币余额不足，无法退款");
            }
            writeTx(userId, "REFUND", -order.getCoins(), balance(userId), refund.getRefundNo(),
                    "充值退款 " + order.getOrderNo());
        }

        // 2) 渠道原路退款
        String channelRefundNo;
        try {
            channelRefundNo = switch (channel) {
                case METHOD_ALIPAY -> alipayPayService.refund(order.getOrderNo(), refund.getRefundNo(),
                        order.getAmount(), refund.getReason());
                case METHOD_WXPAY -> wxpayPayService.refund(order.getOrderNo(), refund.getRefundNo(),
                        order.getAmount(), refund.getReason());
                default -> "MOCK-" + refund.getRefundNo();
            };
        } catch (Exception e) {
            channelRefundNo = null;
            log.warn("[退款] 渠道调用异常 orderNo={}：{}", order.getOrderNo(), e.getMessage());
        }
        if (!StringUtils.hasText(channelRefundNo)) {
            // 渠道失败：把星币还回去，退款单置 FAILED
            earn(userId, order.getCoins(), refund.getRefundNo() + "-RB", "退款失败退回 " + order.getOrderNo());
            failRefund(refund, "渠道退款失败");
            throw new BizException(CODE_PAY_CHANNEL, "渠道退款失败，星币已退回，请稍后再试或联系客服");
        }

        refund.setStatus(PayRefund.STATUS_SUCCESS);
        refund.setChannelRefundNo(channelRefundNo);
        refund.setRefundTime(LocalDateTime.now());
        payRefundMapper.updateById(refund);

        CoinOrder update = new CoinOrder();
        update.setId(order.getId());
        update.setStatus(STATUS_REFUNDED);
        coinOrderMapper.updateById(update);
        log.info("[退款成功] userId={} orderNo={} refundNo={} channel={} amount={} coins={}",
                userId, order.getOrderNo(), refund.getRefundNo(), channel, order.getAmount(), order.getCoins());
        return refundCard(refund);
    }

    private void failRefund(PayRefund refund, String message) {
        refund.setStatus(PayRefund.STATUS_FAILED);
        refund.setMessage(message);
        payRefundMapper.updateById(refund);
    }

    private Map<String, Object> refundCard(PayRefund refund) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("refundNo", refund.getRefundNo());
        data.put("orderNo", refund.getOrderNo());
        data.put("amount", refund.getAmount());
        data.put("coins", refund.getCoins());
        data.put("channel", refund.getChannel());
        data.put("status", refund.getStatus());
        data.put("channelRefundNo", refund.getChannelRefundNo());
        data.put("message", refund.getMessage());
        data.put("refundTime", refund.getRefundTime());
        return data;
    }

    @Override
    public List<Map<String, Object>> rechargeOrders(Long userId, String status, Integer limit) {
        int size = limit == null || limit < 1 ? 20 : Math.min(limit, 100);
        LambdaQueryWrapper<CoinOrder> wrapper = new LambdaQueryWrapper<CoinOrder>()
                .eq(CoinOrder::getUserId, userId)
                .eq(CoinOrder::getType, TYPE_RECHARGE)
                .orderByDesc(CoinOrder::getId)
                .last("limit " + size);
        if (StringUtils.hasText(status)) {
            wrapper.eq(CoinOrder::getStatus, status.trim().toUpperCase());
        }
        List<CoinOrder> orders = coinOrderMapper.selectList(wrapper);
        List<Map<String, Object>> list = new ArrayList<>();
        for (CoinOrder order : orders) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", order.getId());
            item.put("orderNo", order.getOrderNo());
            item.put("coins", order.getCoins());
            item.put("amount", order.getAmount());
            item.put("status", order.getStatus());
            item.put("channel", order.getChannel());
            item.put("createTime", order.getCreateTime());
            item.put("payTime", order.getPayTime());
            PayRefund refund = payRefundMapper.selectOne(new LambdaQueryWrapper<PayRefund>()
                    .eq(PayRefund::getOrderNo, order.getOrderNo())
                    .orderByDesc(PayRefund::getId)
                    .last("limit 1"));
            item.put("refundStatus", refund == null ? null : refund.getStatus());
            item.put("refundNo", refund == null ? null : refund.getRefundNo());
            item.put("refundable", STATUS_PAID.equals(order.getStatus())
                    && (refund == null || !PayRefund.STATUS_SUCCESS.equals(refund.getStatus())));
            list.add(item);
        }
        return list;
    }

    @Override
    public List<PayRefund> refunds(Long userId) {
        return payRefundMapper.selectList(new LambdaQueryWrapper<PayRefund>()
                .eq(PayRefund::getUserId, userId)
                .orderByDesc(PayRefund::getId)
                .last("limit 20"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reconcilePending(Integer limit) {
        int size = limit == null || limit < 1 ? 30 : Math.min(limit, 200);
        List<CoinOrder> pending = coinOrderMapper.selectList(new LambdaQueryWrapper<CoinOrder>()
                .eq(CoinOrder::getType, TYPE_RECHARGE)
                .eq(CoinOrder::getStatus, STATUS_PENDING)
                .lt(CoinOrder::getCreateTime, LocalDateTime.now().minusMinutes(2))
                .orderByAsc(CoinOrder::getId)
                .last("limit " + size));
        int paid = 0;
        int closed = 0;
        int still = 0;
        for (CoinOrder order : pending) {
            String channel = order.getChannel();
            boolean success = false;
            boolean cancel = false;
            String tradeNo = null;
            if (METHOD_WXPAY.equals(channel) && wxpayPayService.isEnabled()) {
                Map<String, Object> q = wxpayPayService.query(order.getOrderNo());
                String state = String.valueOf(q.get("tradeState"));
                success = "SUCCESS".equals(state);
                cancel = "CLOSED".equals(state) || "REVOKED".equals(state) || "PAYERROR".equals(state);
                tradeNo = q.get("transactionId") == null ? null : String.valueOf(q.get("transactionId"));
            } else if (METHOD_ALIPAY.equals(channel) && alipayPayService.isEnabled()) {
                String state = alipayPayService.queryTradeState(order.getOrderNo());
                success = "TRADE_SUCCESS".equals(state) || "TRADE_FINISHED".equals(state);
                cancel = "TRADE_CLOSED".equals(state);
            } else if (METHOD_MOCK.equals(channel)) {
                continue;
            }
            boolean timeout = order.getCreateTime() != null
                    && order.getCreateTime().isBefore(LocalDateTime.now().minusHours(2));
            if (success) {
                if (settleRecharge(order.getOrderNo(), tradeNo,
                        order.getAmount(), channel)) {
                    paid++;
                }
            } else if (cancel || timeout) {
                CoinOrder update = new CoinOrder();
                update.setId(order.getId());
                update.setStatus(STATUS_CANCELLED);
                coinOrderMapper.updateById(update);
                closed++;
            } else {
                still++;
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("checked", pending.size());
        data.put("paid", paid);
        data.put("closed", closed);
        data.put("pending", still);
        data.put("time", LocalDateTime.now());
        if (!pending.isEmpty()) {
            log.info("[交易对账] 检查 {} 笔待支付：入账 {} 笔、关闭 {} 笔、仍在等待 {} 笔",
                    pending.size(), paid, closed, still);
        }
        return data;
    }

    /* ------------------------------------------------------------------ */

    private void ensureWallet(Long userId) {
        walletMapper.ensureWallet(userId);
    }

    /** 幂等判重：同一用户同一业务流水号同类型变动只允许一次 */
    private boolean alreadyApplied(Long userId, String bizNo, String changeType) {
        if (!StringUtils.hasText(bizNo)) {
            return false;
        }
        Long count = walletTxMapper.selectCount(new LambdaQueryWrapper<WalletTx>()
                .eq(WalletTx::getUserId, userId)
                .eq(WalletTx::getBizNo, bizNo)
                .eq(WalletTx::getChangeType, changeType));
        return count != null && count > 0;
    }

    /** 模拟充值是否可用：显式配置 + 非 prod 环境双保险 */
    private boolean mockEnabled() {
        return mockEnabledConfig && !environment.acceptsProfiles(Profiles.of("prod"));
    }

    private void writeTx(Long userId, String type, long coins, long after, String bizNo, String remark) {
        WalletTx tx = new WalletTx();
        tx.setUserId(userId);
        tx.setChangeType(type);
        tx.setCoins(coins);
        tx.setBalanceAfter(after);
        tx.setBizNo(bizNo);
        tx.setRemark(remark);
        walletTxMapper.insert(tx);
    }

    private static BigDecimal coinsToYuan(long coins) {
        return BigDecimal.valueOf(coins)
                .divide(BigDecimal.valueOf(COINS_PER_YUAN), 2, RoundingMode.HALF_UP);
    }

    /** 归一化支付方式：缺省/未知一律返回 null，由调用方拒绝（不再静默回落模拟支付） */
    private static String normalize(String method) {
        if (!StringUtils.hasText(method)) {
            return null;
        }
        String value = method.trim().toUpperCase();
        if (METHOD_ALIPAY.equals(value) || METHOD_WXPAY.equals(value) || METHOD_MOCK.equals(value)) {
            return value;
        }
        return null;
    }

    /** 提现渠道：缺省按支付宝，未知返回 null 拒绝 */
    private static String normalizeChannel(String channel) {
        if (!StringUtils.hasText(channel)) {
            return METHOD_ALIPAY;
        }
        String value = channel.trim().toUpperCase();
        if (METHOD_ALIPAY.equals(value) || METHOD_WXPAY.equals(value)) {
            return value;
        }
        return null;
    }
}
