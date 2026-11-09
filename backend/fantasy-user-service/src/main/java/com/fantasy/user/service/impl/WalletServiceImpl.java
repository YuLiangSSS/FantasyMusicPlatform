package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.config.PayProperties;
import com.fantasy.user.entity.CoinOrder;
import com.fantasy.user.entity.Wallet;
import com.fantasy.user.entity.WalletTx;
import com.fantasy.user.mapper.CoinOrderMapper;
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
        String qrCode = alipayPayService.precreate(order.getOrderNo(), order.getAmount(), subject);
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
