package com.fantasy.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.entity.CoinOrder;
import com.fantasy.user.entity.RewardAccount;
import com.fantasy.user.entity.RewardTx;
import com.fantasy.user.mapper.CoinOrderMapper;
import com.fantasy.user.mapper.RewardAccountMapper;
import com.fantasy.user.mapper.RewardTxMapper;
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
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 用户签到收益账户（SRS 2.12）。
 *
 * <p>与星币钱包分开记账：
 * <ul>
 *   <li>签到奖励写入 {@code t_reward_account.balance}，不再进入星币钱包；</li>
 *   <li>提现只能从签到收益余额扣减，充值来的星币不可提现；</li>
 *   <li>每次变动都写 {@code t_reward_tx} 流水，签到按「用户 + 日期」幂等。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RewardAccountService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final String TYPE_SIGNIN = "SIGNIN";
    private static final String TYPE_WITHDRAW = "WITHDRAW";
    private static final String PREFIX_WITHDRAW = "WD";

    /** 提现门槛：起步 100 星币（≈1 元），且只能是 100 的整数倍 */
    public static final long MIN_WITHDRAW_COINS = 100;
    public static final long WITHDRAW_STEP_COINS = 100;

    private final RewardAccountMapper accountMapper;
    private final RewardTxMapper txMapper;
    private final CoinOrderMapper coinOrderMapper;
    private final WalletService walletService;
    private final com.fantasy.user.mapper.UserThirdAccountMapper thirdAccountMapper;

    /** 签到收益余额 */
    public long balance(Long userId) {
        ensureAccount(userId);
        RewardAccount account = accountMapper.selectById(userId);
        return account == null || account.getBalance() == null ? 0L : account.getBalance();
    }

    /** 收益账户总览：签到收益余额、累计获得、星币钱包余额（只读展示）与最近流水 */
    public Map<String, Object> overview(Long userId) {
        ensureAccount(userId);
        RewardAccount account = accountMapper.selectById(userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("balance", account == null || account.getBalance() == null ? 0L : account.getBalance());
        result.put("totalEarned", account == null || account.getTotalEarned() == null ? 0L : account.getTotalEarned());
        result.put("walletBalance", walletService.balance(userId));
        result.put("transactions", transactions(userId, 10));
        return result;
    }

    public List<RewardTx> transactions(Long userId, int limit) {
        int size = Math.min(Math.max(limit, 1), 50);
        return txMapper.selectList(new LambdaQueryWrapper<RewardTx>()
                .eq(RewardTx::getUserId, userId)
                .orderByDesc(RewardTx::getId)
                .last("limit " + size));
    }

    /** 签到入账（bizNo 幂等：同一流水号只入账一次） */
    @Transactional(rollbackFor = Exception.class)
    public void earn(Long userId, long coins, String bizNo, String remark) {
        if (coins <= 0) {
            return;
        }
        ensureAccount(userId);
        if (StringUtils.hasText(bizNo)) {
            Long exists = txMapper.selectCount(new LambdaQueryWrapper<RewardTx>()
                    .eq(RewardTx::getUserId, userId)
                    .eq(RewardTx::getType, TYPE_SIGNIN)
                    .eq(RewardTx::getBizNo, bizNo));
            if (exists != null && exists > 0) {
                log.info("[签到收益] 重复入账已忽略 userId={} bizNo={}", userId, bizNo);
                return;
            }
        }
        accountMapper.addBalance(userId, coins);
        RewardAccount account = accountMapper.selectById(userId);
        writeTx(userId, TYPE_SIGNIN, coins, account == null || account.getBalance() == null ? coins : account.getBalance(),
                bizNo, remark);
        log.info("[签到收益] 入账 userId={} coins={} bizNo={}", userId, coins, bizNo);
    }

    /** 提现：只扣签到收益余额，生成提现单（account_type=REWARD），等运营打款 */
    @Transactional(rollbackFor = Exception.class)
    public CoinOrder withdraw(Long userId, long coins, String channel) {
        if (coins <= 0) {
            throw new BizException(400, "提现星币数量不合法");
        }
        if (coins < MIN_WITHDRAW_COINS) {
            throw new BizException(400, "签到收益提现至少 " + MIN_WITHDRAW_COINS + " 星币（≈ "
                    + coinsToYuan(MIN_WITHDRAW_COINS).toPlainString() + " 元）");
        }
        if (coins % WITHDRAW_STEP_COINS != 0) {
            throw new BizException(400, "提现数量必须是 " + WITHDRAW_STEP_COINS + " 星币的整数倍");
        }
        String payChannel = normalizeChannel(channel);
        // 提现前必须已绑定收款账户（SVC-01），未绑定直接拒绝
        Long accounts = thirdAccountMapper.selectCount(
                new LambdaQueryWrapper<com.fantasy.user.entity.UserThirdAccount>()
                        .eq(com.fantasy.user.entity.UserThirdAccount::getUserId, userId));
        if (accounts == null || accounts == 0) {
            throw new BizException(400, "请先在个人中心绑定收款账户后再申请提现");
        }
        ensureAccount(userId);
        if (accountMapper.addBalance(userId, -coins) == 0) {
            throw new BizException(400, "签到收益余额不足（充值星币不能提现）");
        }
        RewardAccount account = accountMapper.selectById(userId);
        long after = account == null || account.getBalance() == null ? 0L : account.getBalance();

        CoinOrder order = new CoinOrder();
        order.setOrderNo(PREFIX_WITHDRAW + LocalDateTime.now().format(TIME_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000)));
        order.setUserId(userId);
        order.setType(TYPE_WITHDRAW);
        order.setAccountType("REWARD");
        order.setCoins(coins);
        order.setAmount(coinsToYuan(coins));
        order.setStatus("PENDING");
        order.setChannel(payChannel);
        coinOrderMapper.insert(order);

        writeTx(userId, TYPE_WITHDRAW, -coins, after, order.getOrderNo(),
                "签到收益提现到" + ("WXPAY".equals(payChannel) ? "微信" : "支付宝"));
        log.info("[签到收益提现] userId={} orderNo={} coins={} channel={}",
                userId, order.getOrderNo(), coins, payChannel);
        return order;
    }

    private void ensureAccount(Long userId) {
        accountMapper.init(userId);
    }

    private void writeTx(Long userId, String type, long coins, long balanceAfter, String bizNo, String remark) {
        RewardTx tx = new RewardTx();
        tx.setUserId(userId);
        tx.setType(type);
        tx.setCoins(coins);
        tx.setBalanceAfter(balanceAfter);
        tx.setBizNo(bizNo);
        tx.setRemark(remark);
        txMapper.insert(tx);
    }

    private BigDecimal coinsToYuan(long coins) {
        return BigDecimal.valueOf(coins).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private String normalizeChannel(String channel) {
        if (!StringUtils.hasText(channel)) {
            return "ALIPAY";
        }
        String value = channel.trim().toUpperCase(Locale.ROOT);
        if (!"ALIPAY".equals(value) && !"WXPAY".equals(value)) {
            throw new BizException(400, "提现渠道只能是支付宝或微信");
        }
        return value;
    }
}
