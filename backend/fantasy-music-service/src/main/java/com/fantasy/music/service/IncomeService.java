package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.music.entity.SingerIncome;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.entity.WithdrawApply;
import com.fantasy.music.mapper.SingerIncomeMapper;
import com.fantasy.music.mapper.SingerInfoMapper;
import com.fantasy.music.mapper.WithdrawApplyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 歌手收益与提现（SRS SET-02 提现 / SET-03 分成结算）。
 *
 * <p>账务模型（全部以星币计）：
 * <ul>
 *   <li>打赏、收费单曲分成实时写入 {@code t_singer_income}，状态 PENDING（待结算）；</li>
 *   <li>管理员按月份执行结算，把该月 PENDING 置为 SETTLED，此后才可提现；</li>
 *   <li>提现只允许 1000 / 5000 / 10000 星币三档（折算 7 / 40 / 90 元），
 *       申请即占用额度（PENDING 申请），管理员打款转 PAID、驳回转 REJECTED 释放额度。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IncomeService {

    /** 收费单曲分成比例：歌手 70%，平台 30% */
    public static final double PURCHASE_SHARE_RATE = 0.5;
    /** 打赏分成比例（SRS SET-03：歌手 50%，平台 50%） */
    public static final double TIP_SHARE_RATE = 0.5;

    /** 提现档位：星币 → 人民币（元） */
    private static final Map<Long, Long> WITHDRAW_TIERS = Map.of(
            1000L, 7L,
            5000L, 40L,
            10000L, 90L);

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_SETTLED = "SETTLED";
    private static final String STATUS_WITHDRAWN = "WITHDRAWN";

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final DateTimeFormatter BATCH_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final SingerIncomeMapper incomeMapper;
    private final WithdrawApplyMapper withdrawMapper;
    private final SingerInfoMapper singerMapper;

    // ---------------------------------------------------------------- 入账

    /** 打赏入账（bizNo 幂等：同一流水号只入账一次；歌手 50% 分成） */
    public void recordTip(Long singerId, Long coins, String bizNo) {
        if (coins == null || coins <= 0) {
            return;
        }
        record(singerId, "TIP", (long) Math.floor(coins * TIP_SHARE_RATE), bizNo);
    }

    /** 收费单曲分成入账：按 {@link #PURCHASE_SHARE_RATE} 折算，向下取整 */
    public void recordPurchase(Long singerId, Long priceCoins, String bizNo) {
        if (priceCoins == null || priceCoins <= 0) {
            return;
        }
        long share = (long) Math.floor(priceCoins * PURCHASE_SHARE_RATE);
        record(singerId, "PURCHASE", share, bizNo);
    }

    private void record(Long singerId, String bizType, Long coins, String bizNo) {
        if (singerId == null || coins == null || coins <= 0) {
            return;
        }
        if (StringUtils.hasText(bizNo)) {
            Long exists = incomeMapper.selectCount(new LambdaQueryWrapper<SingerIncome>()
                    .eq(SingerIncome::getBizNo, bizNo)
                    .eq(SingerIncome::getBizType, bizType));
            if (exists != null && exists > 0) {
                return;
            }
        }
        SingerIncome income = new SingerIncome();
        income.setSingerId(singerId);
        income.setBizType(bizType);
        income.setBizNo(bizNo);
        income.setCoins(coins);
        income.setStatus(STATUS_PENDING);
        income.setBillMonth(LocalDateTime.now().format(MONTH_FMT));
        incomeMapper.insert(income);
        log.info("[收益入账] singerId={} type={} coins={} bizNo={}", singerId, bizType, coins, bizNo);
    }

    // ---------------------------------------------------------------- 查询

    /** 我的收益汇总：{ total, pending, settled, withdrawn, withdrawable, tiers } */
    public Map<String, Object> summary(SingerInfo singer) {
        List<SingerIncome> list = incomeMapper.selectList(new LambdaQueryWrapper<SingerIncome>()
                .eq(SingerIncome::getSingerId, singer.getId()));
        long total = list.stream().mapToLong(i -> i.getCoins() == null ? 0 : i.getCoins()).sum();
        long pending = list.stream().filter(i -> STATUS_PENDING.equals(i.getStatus()))
                .mapToLong(i -> i.getCoins() == null ? 0 : i.getCoins()).sum();
        long settled = list.stream().filter(i -> STATUS_SETTLED.equals(i.getStatus()))
                .mapToLong(i -> i.getCoins() == null ? 0 : i.getCoins()).sum();
        long withdrawn = list.stream().filter(i -> STATUS_WITHDRAWN.equals(i.getStatus()))
                .mapToLong(i -> i.getCoins() == null ? 0 : i.getCoins()).sum();
        long applying = withdrawMapper.selectList(new LambdaQueryWrapper<WithdrawApply>()
                        .eq(WithdrawApply::getSingerId, singer.getId())
                        .eq(WithdrawApply::getStatus, STATUS_PENDING))
                .stream().mapToLong(w -> w.getCoins() == null ? 0 : w.getCoins()).sum();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("singerId", singer.getId());
        result.put("total", total);
        result.put("pending", pending);
        result.put("settled", settled);
        result.put("withdrawn", withdrawn);
        result.put("applying", applying);
        result.put("withdrawable", Math.max(0, settled - applying));
        result.put("tiers", WITHDRAW_TIERS.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(e -> {
                    Map<String, Object> tier = new LinkedHashMap<>();
                    tier.put("coins", e.getKey());
                    tier.put("amountYuan", e.getValue());
                    return tier;
                }).toList());
        return result;
    }

    /** 我的收益账单（可按月份过滤） */
    public PageResult<SingerIncome> list(SingerInfo singer, String month, int page, int size) {
        LambdaQueryWrapper<SingerIncome> wrapper = new LambdaQueryWrapper<SingerIncome>()
                .eq(SingerIncome::getSingerId, singer.getId())
                .eq(StringUtils.hasText(month), SingerIncome::getBillMonth, month)
                .orderByDesc(SingerIncome::getId);
        Page<SingerIncome> p = incomeMapper.selectPage(new Page<>(Math.max(page, 1), clamp(size)), wrapper);
        return PageResult.of(p.getRecords(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    // ---------------------------------------------------------------- 结算（管理员）

    /** 按月份结算：该月 PENDING → SETTLED，返回 { batch, month, count, coins } */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> settleMonth(String month) {
        String target = StringUtils.hasText(month) ? month.trim() : LocalDateTime.now().format(MONTH_FMT);
        List<SingerIncome> pending = incomeMapper.selectList(new LambdaQueryWrapper<SingerIncome>()
                .eq(SingerIncome::getBillMonth, target)
                .eq(SingerIncome::getStatus, STATUS_PENDING));
        if (pending.isEmpty()) {
            throw new BizException("账期 " + target + " 没有待结算收益");
        }
        String batch = "ST" + LocalDateTime.now().format(BATCH_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
        LocalDateTime now = LocalDateTime.now();
        for (SingerIncome income : pending) {
            SingerIncome update = new SingerIncome();
            update.setId(income.getId());
            update.setStatus(STATUS_SETTLED);
            update.setSettleBatch(batch);
            update.setSettleTime(now);
            incomeMapper.updateById(update);
        }
        long coins = pending.stream().mapToLong(i -> i.getCoins() == null ? 0 : i.getCoins()).sum();
        log.info("[收益结算] 账期 {} 结算 {} 笔，共 {} 星币，批次 {}", target, pending.size(), coins, batch);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("batch", batch);
        result.put("month", target);
        result.put("count", pending.size());
        result.put("coins", coins);
        return result;
    }

    // ---------------------------------------------------------------- 提现（歌手）

    /** 申请提现：只允许三档，且占用已结算收益额度 */
    @Transactional(rollbackFor = Exception.class)
    public WithdrawApply applyWithdraw(SingerInfo singer, Long userId, Long coins, String channel, String account) {
        long amount = coins == null ? 0 : coins;
        Long amountYuan = WITHDRAW_TIERS.get(amount);
        if (amountYuan == null) {
            throw new BizException("提现档位只能是 1000 / 5000 / 10000 星币");
        }
        Map<String, Object> stat = summary(singer);
        long withdrawable = ((Number) stat.get("withdrawable")).longValue();
        if (withdrawable < amount) {
            throw new BizException("可提现收益不足（当前可提 " + withdrawable + " 星币，收益需先完成结算）");
        }

        WithdrawApply apply = new WithdrawApply();
        apply.setUserId(userId);
        apply.setSingerId(singer.getId());
        apply.setCoins(amount);
        apply.setAmountYuan(amountYuan);
        apply.setStatus(STATUS_PENDING);
        apply.setChannel(normalizeChannel(channel));
        apply.setAccount(StringUtils.hasText(account) ? account.trim() : null);
        withdrawMapper.insert(apply);
        log.info("[提现申请] userId={} singerId={} coins={} 元={}", userId, singer.getId(), amount, amountYuan);
        return withdrawMapper.selectById(apply.getId());
    }

    /** 我的提现记录 */
    public PageResult<WithdrawApply> myWithdrawals(SingerInfo singer, int page, int size) {
        Page<WithdrawApply> p = withdrawMapper.selectPage(new Page<>(Math.max(page, 1), clamp(size)),
                new LambdaQueryWrapper<WithdrawApply>()
                        .eq(WithdrawApply::getSingerId, singer.getId())
                        .orderByDesc(WithdrawApply::getId));
        return PageResult.of(p.getRecords(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    // ---------------------------------------------------------------- 提现审核（管理员）

    public PageResult<WithdrawApply> adminWithdrawals(String status, int page, int size) {
        LambdaQueryWrapper<WithdrawApply> wrapper = new LambdaQueryWrapper<WithdrawApply>()
                .eq(StringUtils.hasText(status), WithdrawApply::getStatus,
                        StringUtils.hasText(status) ? status.trim().toUpperCase(Locale.ROOT) : null)
                .orderByAsc(WithdrawApply::getStatus)
                .orderByDesc(WithdrawApply::getId);
        Page<WithdrawApply> p = withdrawMapper.selectPage(new Page<>(Math.max(page, 1), clamp(size)), wrapper);
        return PageResult.of(p.getRecords(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    /**
     * 处理提现：PAY 打款完成（占用的已结算收益转 WITHDRAWN）、REJECT 驳回（释放额度）。
     */
    @Transactional(rollbackFor = Exception.class)
    public WithdrawApply handle(Long adminId, Long applyId, String action, String note) {
        WithdrawApply apply = withdrawMapper.selectById(applyId);
        if (apply == null) {
            throw new BizException("提现申请不存在");
        }
        if (!STATUS_PENDING.equals(apply.getStatus())) {
            throw new BizException("该提现申请已处理");
        }
        String act = StringUtils.hasText(action) ? action.trim().toUpperCase(Locale.ROOT) : "";
        boolean pay = "PAY".equals(act) || "PAID".equals(act);
        boolean reject = "REJECT".equals(act) || "REJECTED".equals(act);
        if (!pay && !reject) {
            throw new BizException("处理结果只能是打款（PAY）或驳回（REJECT）");
        }

        if (pay) {
            // 按时间顺序把该歌手的已结算收益标记为已提现，直到覆盖本次提现额度；
            // 若最后一笔金额大于剩余额度，把差额拆成一条新的「已结算」记录保留，避免多扣收益
            long remaining = apply.getCoins() == null ? 0 : apply.getCoins();
            List<SingerIncome> settled = incomeMapper.selectList(new LambdaQueryWrapper<SingerIncome>()
                    .eq(SingerIncome::getSingerId, apply.getSingerId())
                    .eq(SingerIncome::getStatus, STATUS_SETTLED)
                    .orderByAsc(SingerIncome::getId));
            for (SingerIncome income : settled) {
                if (remaining <= 0) {
                    break;
                }
                long coins = income.getCoins() == null ? 0 : income.getCoins();
                SingerIncome update = new SingerIncome();
                update.setId(income.getId());
                update.setStatus(STATUS_WITHDRAWN);
                incomeMapper.updateById(update);
                if (coins > remaining) {
                    SingerIncome carry = new SingerIncome();
                    carry.setSingerId(income.getSingerId());
                    carry.setBizType(income.getBizType());
                    carry.setBizNo(income.getBizNo() + "-CARRY" + apply.getId());
                    carry.setCoins(coins - remaining);
                    carry.setStatus(STATUS_SETTLED);
                    carry.setBillMonth(income.getBillMonth());
                    carry.setSettleBatch(income.getSettleBatch());
                    carry.setSettleTime(income.getSettleTime());
                    incomeMapper.insert(carry);
                    remaining = 0;
                } else {
                    remaining -= coins;
                }
            }
        }

        WithdrawApply update = new WithdrawApply();
        update.setId(apply.getId());
        update.setStatus(pay ? "PAID" : "REJECTED");
        update.setOperatorId(adminId);
        update.setNote(StringUtils.hasText(note) ? note.trim() : null);
        update.setHandleTime(LocalDateTime.now());
        withdrawMapper.updateById(update);
        log.info("[提现审核] 管理员 {} 处理申请 {} → {}", adminId, apply.getId(), update.getStatus());
        return withdrawMapper.selectById(apply.getId());
    }

    private String normalizeChannel(String channel) {
        if (!StringUtils.hasText(channel)) {
            return "ALIPAY";
        }
        String value = channel.trim().toUpperCase(Locale.ROOT);
        return switch (value) {
            case "ALIPAY", "WXPAY", "BANK" -> value;
            default -> throw new BizException("不支持的收款渠道");
        };
    }

    private int clamp(int size) {
        return Math.min(Math.max(size, 1), 50);
    }

    /** 供创作者看板使用：某歌手的收益汇总 */
    public Map<String, Object> summaryBySingerId(Long singerId) {
        SingerInfo singer = singerMapper.selectById(singerId);
        if (singer == null) {
            throw new BizException("歌手不存在");
        }
        return summary(singer);
    }
}
