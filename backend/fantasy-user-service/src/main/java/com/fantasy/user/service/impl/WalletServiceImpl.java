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
import com.fantasy.user.service.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
    private final PayProperties payProperties;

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
            throw new BizException(CODE_PAY_CHANNEL,
                    "微信支付未配置（需要你己方的商户号、APIv3 密钥与商户证书），请先用支付宝或模拟充值");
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
    public boolean settleRecharge(String orderNo, String tradeNo) {
        CoinOrder order = coinOrderMapper.selectOne(new LambdaQueryWrapper<CoinOrder>()
                .eq(CoinOrder::getOrderNo, orderNo));
        if (order == null) {
            log.warn("[星币充值回调] 找不到订单 orderNo={}", orderNo);
            return false;
        }
        if (!TYPE_RECHARGE.equals(order.getType())) {
            return false;
        }
        if (STATUS_PAID.equals(order.getStatus())) {
            return true;
        }
        return settleRechargeInternal(order, tradeNo, METHOD_ALIPAY);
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
        order.setChannel(normalizeChannel(channel));
        coinOrderMapper.insert(order);
        writeTx(userId, "WITHDRAW", -coins, after, order.getOrderNo(),
                "提现到" + (METHOD_WXPAY.equalsIgnoreCase(channel) ? "微信" : "支付宝"));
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

    private static String normalize(String method) {
        if (!StringUtils.hasText(method)) {
            return METHOD_MOCK;
        }
        String value = method.trim().toUpperCase();
        if (METHOD_ALIPAY.equals(value) || METHOD_WXPAY.equals(value)) {
            return value;
        }
        return METHOD_MOCK;
    }

    private static String normalizeChannel(String channel) {
        return METHOD_WXPAY.equals(normalize(channel)) ? METHOD_WXPAY : METHOD_ALIPAY;
    }
}
