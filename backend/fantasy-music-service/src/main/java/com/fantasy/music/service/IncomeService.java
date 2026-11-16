package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.music.dto.SingerPlayStat;
import com.fantasy.music.entity.ShareRule;
import com.fantasy.music.entity.SingerIncome;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.entity.WithdrawApply;
import com.fantasy.music.mapper.ShareRuleMapper;
import com.fantasy.music.mapper.ShareStatMapper;
import com.fantasy.music.mapper.SingerIncomeMapper;
import com.fantasy.music.mapper.SingerInfoMapper;
import com.fantasy.music.mapper.WithdrawApplyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 歌手收益与提现（SRS SET-02 提现 / SET-03 分成结算）。
 *
 * <p>账务模型（全部以星币计）：
 * <ul>
 *   <li>打赏、收费单曲分成实时写入 {@code t_singer_income}，状态 PENDING（待结算）；</li>
 *   <li>会员费与广告收入在月度结算时按「会员收听 / 全站播放」占比平分给歌手；</li>
 *   <li>四类分成比例由 {@code t_share_rule} 配置（默认打赏 50%、购曲 70%、会员 50%、广告 50%）；</li>
 *   <li>管理员按月份执行结算，把该月 PENDING 置为 SETTLED，此后才可提现；</li>
 *   <li>提现只允许 1000 / 5000 / 10000 星币三档（折算 7 / 40 / 90 元），
 *       申请即占用额度（PENDING 申请），管理员打款转 PAID、驳回转 REJECTED 释放额度。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IncomeService {

    /** 收入类型：打赏 / 购曲 / 会员费 / 广告 */
    public static final String TYPE_TIP = "TIP";
    public static final String TYPE_PURCHASE = "PURCHASE";
    public static final String TYPE_MEMBERSHIP = "MEMBERSHIP";
    public static final String TYPE_AD = "AD";

    /** 分成规则缺失时的兜底比例（百分数） */
    private static final Map<String, Integer> DEFAULT_RATES = Map.of(
            TYPE_TIP, 50,
            TYPE_PURCHASE, 70,
            TYPE_MEMBERSHIP, 50,
            TYPE_AD, 50);

    private static final Map<String, String> RULE_NAMES = Map.of(
            TYPE_TIP, "打赏分成",
            TYPE_PURCHASE, "购曲分成",
            TYPE_MEMBERSHIP, "会员费分成",
            TYPE_AD, "广告分成");

    private static final List<String> RULE_TYPES = List.of(TYPE_TIP, TYPE_PURCHASE, TYPE_MEMBERSHIP, TYPE_AD);

    /** 提现档位：星币 → 人民币（元） */
    private static final Map<Long, Long> WITHDRAW_TIERS = Map.of(
            1000L, 7L,
            5000L, 40L,
            10000L, 90L);

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_SETTLED = "SETTLED";
    private static final String STATUS_WITHDRAWN = "WITHDRAWN";

    /** 会员费收入折算：1 元 = 100 星币（与钱包充值口径一致） */
    private static final long COINS_PER_YUAN = 100;
    /** 每条广告有效播放折算的广告收入：0.1 元 = 10 星币 */
    private static final long AD_COIN_PER_VIEW = 10;

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final DateTimeFormatter BATCH_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final SingerIncomeMapper incomeMapper;
    private final WithdrawApplyMapper withdrawMapper;
    private final SingerInfoMapper singerMapper;
    private final ShareRuleMapper shareRuleMapper;
    private final ShareStatMapper shareStatMapper;

    // ---------------------------------------------------------------- 入账

    /** 打赏入账（bizNo 幂等：同一流水号只入账一次；按 t_share_rule 的 TIP 比例分成） */
    public void recordTip(Long singerId, Long coins, String bizNo) {
        if (coins == null || coins <= 0) {
            return;
        }
        record(singerId, TYPE_TIP, shareCoins(coins, ratePercent(TYPE_TIP)), bizNo, null);
    }

    /** 收费单曲分成入账：按 t_share_rule 的 PURCHASE 比例折算，向下取整 */
    public void recordPurchase(Long singerId, Long priceCoins, String bizNo) {
        if (priceCoins == null || priceCoins <= 0) {
            return;
        }
        record(singerId, TYPE_PURCHASE, shareCoins(priceCoins, ratePercent(TYPE_PURCHASE)), bizNo, null);
    }

    private long shareCoins(long coins, int ratePercent) {
        return (long) Math.floor(coins * ratePercent / 100.0);
    }

    private void record(Long singerId, String bizType, Long coins, String bizNo, String remark) {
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
        income.setRemark(remark);
        incomeMapper.insert(income);
        log.info("[收益入账] singerId={} type={} coins={} bizNo={}", singerId, bizType, coins, bizNo);
    }

    // ---------------------------------------------------------------- 分成规则

    /** 分成规则列表（缺失的类型按默认比例补齐，首次写入库） */
    public List<Map<String, Object>> rules() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (String type : RULE_TYPES) {
            ShareRule rule = findRule(type);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("ruleType", type);
            item.put("ruleName", rule == null ? RULE_NAMES.get(type) : rule.getRuleName());
            item.put("ratePercent", rule == null ? DEFAULT_RATES.get(type) : rule.getRatePercent());
            item.put("description", rule == null ? null : rule.getDescription());
            item.put("updateBy", rule == null ? null : rule.getUpdateBy());
            item.put("updateTime", rule == null ? null : rule.getUpdateTime());
            result.add(item);
        }
        return result;
    }

    /** 修改分成比例（0~100），并写入操作人 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateRule(Long adminId, String ruleType, Integer ratePercent, String description) {
        String type = normalizeRuleType(ruleType);
        if (ratePercent == null || ratePercent < 0 || ratePercent > 100) {
            throw new BizException("分成比例需在 0~100 之间");
        }
        ShareRule rule = findRule(type);
        if (rule == null) {
            rule = new ShareRule();
            rule.setRuleType(type);
            rule.setRuleName(RULE_NAMES.get(type));
            rule.setRatePercent(ratePercent);
            rule.setDescription(description);
            rule.setUpdateBy(adminId);
            shareRuleMapper.insert(rule);
        } else {
            rule.setRatePercent(ratePercent);
            rule.setDescription(description);
            rule.setUpdateBy(adminId);
            shareRuleMapper.updateById(rule);
        }
        log.info("[分成规则] 管理员 {} 调整 {} 分成比例为 {}%", adminId, type, ratePercent);
        return rules().stream().filter(r -> type.equals(r.get("ruleType"))).findFirst().orElseGet(LinkedHashMap::new);
    }

    private ShareRule findRule(String type) {
        return shareRuleMapper.selectOne(new LambdaQueryWrapper<ShareRule>()
                .eq(ShareRule::getRuleType, type).last("LIMIT 1"));
    }

    /** 某类收入的歌手分成比例（百分数），未配置时用默认值 */
    private int ratePercent(String type) {
        ShareRule rule = findRule(type);
        Integer rate = rule == null ? null : rule.getRatePercent();
        if (rate == null || rate < 0 || rate > 100) {
            return DEFAULT_RATES.getOrDefault(type, 50);
        }
        return rate;
    }

    /** 各收入类型的当前分成比例，供创作者中心展示 */
    public Map<String, Object> rateMap() {
        Map<String, Object> rates = new LinkedHashMap<>();
        for (String type : RULE_TYPES) {
            rates.put(type, ratePercent(type));
        }
        return rates;
    }

    private String normalizeRuleType(String ruleType) {
        if (!StringUtils.hasText(ruleType)) {
            throw new BizException("收入类型不能为空");
        }
        String type = ruleType.trim().toUpperCase(Locale.ROOT);
        if (!RULE_TYPES.contains(type)) {
            throw new BizException("收入类型只能是 TIP / PURCHASE / MEMBERSHIP / AD");
        }
        return type;
    }

    // ---------------------------------------------------------------- 查询

    /** 我的收益汇总：{ total, pending, settled, withdrawn, withdrawable, tiers, rates } */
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
        result.put("rates", rateMap());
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

    /** 按月份结算：先生成会员费 / 广告分成，再将该月 PENDING → SETTLED */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> settleMonth(String month) {
        String target = normalizeMonth(month);
        Map<String, Object> preview = previewShare(target);
        int generated = generateShareIncome(target, preview, preview.get("splits"));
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
        log.info("[收益结算] 账期 {} 结算 {} 笔（新生成分成 {} 笔），共 {} 星币，批次 {}",
                target, pending.size(), generated, coins, batch);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("batch", batch);
        result.put("month", target);
        result.put("count", pending.size());
        result.put("coins", coins);
        result.put("generated", generated);
        result.put("membership", preview.get("membership"));
        result.put("ad", preview.get("ad"));
        return result;
    }

    /**
     * 结算预览：会员费按「当月会员收听占比」平分、广告收入按「当月播放占比」平分。
     *
     * <p>会员收听口径：当月有已支付会员订单的用户，在该月产生的播放；
     * 广告收入口径：每条广告观看折算 1 星币。</p>
     */
    public Map<String, Object> previewShare(String month) {
        String target = normalizeMonth(month);

        BigDecimal memberYuan = shareStatMapper.memberRevenueYuan(target);
        if (memberYuan == null) {
            memberYuan = BigDecimal.ZERO;
        }
        long memberRevenueCoins = memberYuan.multiply(BigDecimal.valueOf(COINS_PER_YUAN))
                .setScale(0, RoundingMode.DOWN).longValue();
        int memberRate = ratePercent(TYPE_MEMBERSHIP);
        long memberPool = memberRevenueCoins * memberRate / 100;

        List<SingerPlayStat> memberPlays = shareStatMapper.memberPlaysBySinger(target);
        long totalMemberPlays = memberPlays.stream().mapToLong(s -> s.getPlays() == null ? 0 : s.getPlays()).sum();
        Map<Long, Long> memberShareMap = allocate(memberPool, memberPlays);

        long adViews = shareStatMapper.adViewCount(target);
        long adRevenueCoins = adViews * AD_COIN_PER_VIEW;
        int adRate = ratePercent(TYPE_AD);
        long adPool = adRevenueCoins * adRate / 100;

        List<SingerPlayStat> plays = shareStatMapper.playsBySinger(target);
        long totalPlays = plays.stream().mapToLong(s -> s.getPlays() == null ? 0 : s.getPlays()).sum();
        Map<Long, Long> adShareMap = allocate(adPool, plays);

        Map<Long, Long> memberPlayMap = new LinkedHashMap<>();
        for (SingerPlayStat stat : memberPlays) {
            memberPlayMap.put(stat.getSingerId(), stat.getPlays() == null ? 0 : stat.getPlays());
        }
        Map<Long, Long> playMap = new LinkedHashMap<>();
        for (SingerPlayStat stat : plays) {
            playMap.put(stat.getSingerId(), stat.getPlays() == null ? 0 : stat.getPlays());
        }

        List<Long> singerIds = new ArrayList<>(playMap.keySet());
        for (Long singerId : memberPlayMap.keySet()) {
            if (!singerIds.contains(singerId)) {
                singerIds.add(singerId);
            }
        }
        Map<Long, String> names = new LinkedHashMap<>();
        if (!singerIds.isEmpty()) {
            for (SingerInfo info : singerMapper.selectBatchIds(singerIds)) {
                names.put(info.getId(), info.getName() == null ? "歌手#" + info.getId() : info.getName());
            }
        }

        List<Map<String, Object>> splits = new ArrayList<>();
        for (Long singerId : singerIds) {
            long memberPlay = memberPlayMap.getOrDefault(singerId, 0L);
            long play = playMap.getOrDefault(singerId, 0L);
            long memberShare = memberShareMap.getOrDefault(singerId, 0L);
            long adShare = adShareMap.getOrDefault(singerId, 0L);
            if (memberShare <= 0 && adShare <= 0) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("singerId", singerId);
            item.put("singerName", names.getOrDefault(singerId, "歌手#" + singerId));
            item.put("memberPlays", memberPlay);
            item.put("memberShareCoins", memberShare);
            item.put("plays", play);
            item.put("adShareCoins", adShare);
            item.put("totalShareCoins", memberShare + adShare);
            splits.add(item);
        }

        Map<String, Object> membership = new LinkedHashMap<>();
        membership.put("revenueYuan", memberYuan.setScale(2, RoundingMode.DOWN));
        membership.put("revenueCoins", memberRevenueCoins);
        membership.put("ratePercent", memberRate);
        membership.put("poolCoins", memberPool);
        membership.put("totalMemberPlays", totalMemberPlays);

        Map<String, Object> ad = new LinkedHashMap<>();
        ad.put("views", adViews);
        ad.put("revenueCoins", adRevenueCoins);
        ad.put("ratePercent", adRate);
        ad.put("poolCoins", adPool);
        ad.put("totalPlays", totalPlays);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("month", target);
        result.put("rules", rules());
        result.put("membership", membership);
        result.put("ad", ad);
        result.put("splits", splits);
        return result;
    }

    /** 按播放占比分摊金额：向下取整，不足 1 星币的零头留在平台侧 */
    private Map<Long, Long> allocate(long pool, List<SingerPlayStat> stats) {
        Map<Long, Long> result = new LinkedHashMap<>();
        long total = stats.stream().mapToLong(s -> s.getPlays() == null ? 0 : s.getPlays()).sum();
        if (pool <= 0 || total <= 0) {
            return result;
        }
        for (SingerPlayStat stat : stats) {
            long plays = stat.getPlays() == null ? 0 : stat.getPlays();
            long share = pool * plays / total;
            if (share > 0) {
                result.put(stat.getSingerId(), share);
            }
        }
        return result;
    }

    /** 生成会员费 / 广告分成账单（bizNo 幂等，重复结算不会重复入账） */
    @SuppressWarnings("unchecked")
    private int generateShareIncome(String month, Map<String, Object> preview, Object splitsRaw) {
        List<Map<String, Object>> splits = (List<Map<String, Object>>) splitsRaw;
        String compact = month.replace("-", "");
        long totalMemberPlays = ((Number) ((Map<String, Object>) preview.get("membership")).get("totalMemberPlays")).longValue();
        int generated = 0;
        for (Map<String, Object> split : splits) {
            Long singerId = ((Number) split.get("singerId")).longValue();
            long memberShare = ((Number) split.get("memberShareCoins")).longValue();
            long memberPlays = ((Number) split.get("memberPlays")).longValue();
            if (memberShare > 0) {
                String percent = totalMemberPlays == 0 ? "0"
                        : BigDecimal.valueOf(memberPlays * 100.0 / totalMemberPlays)
                        .setScale(1, RoundingMode.DOWN).toPlainString();
                String remark = "会员收听平分：" + memberPlays + " / " + totalMemberPlays
                        + " 次会员播放，占 " + percent + "%";
                if (insertShareIfAbsent(singerId, TYPE_MEMBERSHIP, "MB" + compact + "-" + singerId,
                        memberShare, month, remark)) {
                    generated++;
                }
            }
            long adShare = ((Number) split.get("adShareCoins")).longValue();
            if (adShare > 0) {
                long play = ((Number) split.get("plays")).longValue();
                long totalPlays = ((Number) ((Map<String, Object>) preview.get("ad")).get("totalPlays")).longValue();
                String percent = totalPlays == 0 ? "0"
                        : BigDecimal.valueOf(play * 100.0 / totalPlays).setScale(1, RoundingMode.DOWN).toPlainString();
                String remark = "广告收入分成：" + play + " / " + totalPlays + " 次播放，占 " + percent + "%";
                if (insertShareIfAbsent(singerId, TYPE_AD, "AD" + compact + "-" + singerId,
                        adShare, month, remark)) {
                    generated++;
                }
            }
        }
        return generated;
    }

    private boolean insertShareIfAbsent(Long singerId, String bizType, String bizNo, long coins,
                                         String billMonth, String remark) {
        Long exists = incomeMapper.selectCount(new LambdaQueryWrapper<SingerIncome>()
                .eq(SingerIncome::getBizNo, bizNo)
                .eq(SingerIncome::getBizType, bizType));
        if (exists != null && exists > 0) {
            return false;
        }
        SingerIncome income = new SingerIncome();
        income.setSingerId(singerId);
        income.setBizType(bizType);
        income.setBizNo(bizNo);
        income.setCoins(coins);
        income.setStatus(STATUS_PENDING);
        income.setBillMonth(billMonth);
        income.setRemark(remark);
        incomeMapper.insert(income);
        return true;
    }

    private String normalizeMonth(String month) {
        String target = StringUtils.hasText(month) ? month.trim() : LocalDateTime.now().format(MONTH_FMT);
        if (!target.matches("\\d{4}-(0[1-9]|1[0-2])")) {
            throw new BizException("账期格式应为 yyyy-MM");
        }
        return target;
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
                    carry.setRemark(income.getRemark());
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
