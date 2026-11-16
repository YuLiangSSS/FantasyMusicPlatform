package com.fantasy.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.user.entity.StatDaily;
import com.fantasy.user.mapper.DashboardMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 平台经营数据看板（SRS ADM-01）。
 *
 * <p>今日数据实时聚合，趋势读 {@code t_stat_daily} 最近 N 天快照；
 * 每次看板请求都会 upsert 今日快照，保证趋势里的今天总是最新。
 * 待办汇总把审核、举报、申诉、推广、提现等待处理数量集中展示。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int TREND_DAYS = 7;

    private final DashboardMapper dashboardMapper;

    /** 看板数据：{ today, totals, trend, pending, topSongs }；days 支持 7/30/90 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> overview(int days) {
        int range = normalizeDays(days);
        String today = LocalDate.now().toString();
        SystemTile todayStat = build(today);
        upsertToday(today, todayStat);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("today", toMap(todayStat));
        result.put("totals", totals());
        result.put("rangeDays", range);
        result.put("trend", trend(range));
        result.put("pending", pending());
        result.put("topSongs", dashboardMapper.topSongs(7, 5));
        return result;
    }

    private int normalizeDays(int days) {
        if (days == 30 || days == 90) {
            return days;
        }
        return TREND_DAYS;
    }

    /** 手动刷新今日快照（后台按钮） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> refreshToday() {
        String today = LocalDate.now().toString();
        SystemTile stat = build(today);
        upsertToday(today, stat);
        log.info("[运营看板] 已刷新 {} 快照", today);
        return toMap(stat);
    }

    // ---------------------------------------------------------------- 内部

    private SystemTile build(String date) {
        SystemTile tile = new SystemTile();
        tile.date = date;
        tile.newUsers = dashboardMapper.newUsers(date);
        tile.activeUsers = dashboardMapper.activeUsers(date);
        tile.playCount = dashboardMapper.playCount(date);
        tile.rechargeAmount = nz(dashboardMapper.rechargeAmount(date));
        tile.vipAmount = nz(dashboardMapper.vipAmount(date));
        tile.tipCoins = dashboardMapper.tipCoins(date);
        tile.purchaseCount = dashboardMapper.purchaseCount(date);
        return tile;
    }

    private void upsertToday(String date, SystemTile tile) {
        LocalDate day = LocalDate.parse(date);
        StatDaily exist = dashboardMapper.selectOne(new LambdaQueryWrapper<StatDaily>()
                .eq(StatDaily::getStatDate, day).last("limit 1"));
        StatDaily row = exist == null ? new StatDaily() : exist;
        row.setStatDate(day);
        row.setNewUsers(tile.newUsers);
        row.setActiveUsers(tile.activeUsers);
        row.setPlayCount(tile.playCount);
        row.setRechargeAmount(tile.rechargeAmount);
        row.setVipAmount(tile.vipAmount);
        row.setTipCoins(tile.tipCoins);
        row.setPurchaseCount(tile.purchaseCount);
        if (exist == null) {
            dashboardMapper.insert(row);
        } else {
            dashboardMapper.updateById(row);
        }
    }

    private List<Map<String, Object>> trend(int days) {
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(days - 1L);
        List<StatDaily> rows = dashboardMapper.selectList(new LambdaQueryWrapper<StatDaily>()
                .ge(StatDaily::getStatDate, from)
                .orderByAsc(StatDaily::getStatDate));
        Map<String, StatDaily> byDate = new LinkedHashMap<>();
        rows.forEach(r -> byDate.put(r.getStatDate().toString(), r));

        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            String date = from.plusDays(i).toString();
            StatDaily row = byDate.get(date);
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", date);
            point.put("newUsers", row == null ? 0 : row.getNewUsers());
            point.put("activeUsers", row == null ? 0 : row.getActiveUsers());
            point.put("playCount", row == null ? 0 : row.getPlayCount());
            point.put("rechargeAmount", row == null ? BigDecimal.ZERO : nz(row.getRechargeAmount()));
            point.put("vipAmount", row == null ? BigDecimal.ZERO : nz(row.getVipAmount()));
            point.put("tipCoins", row == null ? 0 : row.getTipCoins());
            point.put("purchaseCount", row == null ? 0 : row.getPurchaseCount());
            result.add(point);
        }
        return result;
    }

    private Map<String, Object> totals() {
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("totalUsers", dashboardMapper.totalUsers());
        totals.put("activeVipUsers", dashboardMapper.activeVipUsers());
        totals.put("totalPlays", dashboardMapper.totalPlays());
        totals.put("totalRechargeAmount", nz(dashboardMapper.totalRechargeAmount()));
        totals.put("totalVipAmount", nz(dashboardMapper.totalVipAmount()));
        totals.put("totalTipCoins", dashboardMapper.totalTipCoins());
        totals.put("totalPurchaseCount", dashboardMapper.totalPurchaseCount());
        totals.put("publishedSongs", dashboardMapper.publishedSongs());
        totals.put("totalSingers", dashboardMapper.totalSingers());
        return totals;
    }

    private Map<String, Object> pending() {
        Map<String, Object> pending = new LinkedHashMap<>();
        pending.put("songAudits", dashboardMapper.pendingAuditSongs());
        pending.put("reports", dashboardMapper.pendingReports());
        pending.put("appeals", dashboardMapper.pendingAppeals());
        pending.put("promotions", dashboardMapper.pendingPromotions());
        pending.put("withdrawals", dashboardMapper.pendingWithdrawals());
        return pending;
    }

    private Map<String, Object> toMap(SystemTile tile) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("date", tile.date);
        map.put("newUsers", tile.newUsers);
        map.put("activeUsers", tile.activeUsers);
        map.put("playCount", tile.playCount);
        map.put("rechargeAmount", tile.rechargeAmount);
        map.put("vipAmount", tile.vipAmount);
        map.put("tipCoins", tile.tipCoins);
        map.put("purchaseCount", tile.purchaseCount);
        map.put("revenueAmount", nz(tile.rechargeAmount).add(nz(tile.vipAmount)));
        return map;
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * 播放质量：区间内总播放、有效播放（≥30s）、完播次数与比率，附按天趋势。
     */
    public Map<String, Object> playQuality(int days) {
        int range = normalizeDays(days);
        LocalDate from = LocalDate.now().minusDays(range - 1L);
        String fromDateTime = from + " 00:00:00";
        long plays = dashboardMapper.playCountSince(fromDateTime);
        long effective = dashboardMapper.effectivePlayCountSince(fromDateTime);
        long completed = dashboardMapper.completedPlayCountSince(fromDateTime);
        List<Map<String, Object>> daily = new ArrayList<>();
        for (Map<String, Object> row : dashboardMapper.playQualityDaily(fromDateTime)) {
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", String.valueOf(row.get("day")));
            point.put("plays", ((Number) row.getOrDefault("plays", 0)).longValue());
            point.put("effectivePlays", ((Number) row.getOrDefault("effectivePlays", 0)).longValue());
            point.put("completedPlays", ((Number) row.getOrDefault("completedPlays", 0)).longValue());
            daily.add(point);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rangeDays", range);
        result.put("from", from.toString());
        result.put("to", LocalDate.now().toString());
        result.put("plays", plays);
        result.put("effectivePlays", effective);
        result.put("completedPlays", completed);
        result.put("effectiveRate", plays == 0 ? 0 : Math.round(effective * 1000.0 / plays) / 10.0);
        result.put("completionRate", plays == 0 ? 0 : Math.round(completed * 1000.0 / plays) / 10.0);
        result.put("daily", daily);
        return result;
    }

    // ---------------------------------------------------------------- 收入构成（SRS ADM-01）

    /**
     * 收入构成：会员 / 星币充值 / 打赏 / 单曲购买 / 广告，按所选区间统计金额与占比。
     *
     * <p>口径：会员与充值为订单金额（元）；打赏与购曲按 100 星币 = 1 元折算为流水金额；
     * 广告按每条观看 1 星币折算。区间支持 today / 7d / 30d / 1y。</p>
     */
    public Map<String, Object> revenueComposition(String range) {
        String key = normalizeRange(range);
        LocalDate from = switch (key) {
            case "today" -> LocalDate.now();
            case "30d" -> LocalDate.now().minusDays(29);
            case "1y" -> LocalDate.now().minusDays(364);
            default -> LocalDate.now().minusDays(6);
        };
        String fromDateTime = from + " 00:00:00";

        BigDecimal vip = nz(dashboardMapper.revenueVip(fromDateTime));
        BigDecimal recharge = nz(dashboardMapper.revenueRecharge(fromDateTime));
        BigDecimal tip = coinsToYuan(dashboardMapper.revenueTipCoins(fromDateTime));
        BigDecimal purchase = coinsToYuan(dashboardMapper.revenuePurchaseCoins(fromDateTime));
        BigDecimal ad = BigDecimal.valueOf(dashboardMapper.revenueAdPlays(fromDateTime))
                .multiply(BigDecimal.valueOf(0.1)).setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal total = vip.add(recharge).add(tip).add(purchase).add(ad);
        // 平台净收入：会员/充值全额归平台；打赏、广告平台分成 50%；购曲平台分成 30%
        BigDecimal netVip = vip;
        BigDecimal netRecharge = recharge;
        BigDecimal netTip = scaleYuan(tip.multiply(BigDecimal.valueOf(0.5)));
        BigDecimal netPurchase = scaleYuan(purchase.multiply(BigDecimal.valueOf(0.3)));
        BigDecimal netAd = scaleYuan(ad.multiply(BigDecimal.valueOf(0.5)));
        BigDecimal netTotal = netVip.add(netRecharge).add(netTip).add(netPurchase).add(netAd);

        List<Map<String, Object>> items = new ArrayList<>();
        items.add(revenueItem("vip", "会员收入", vip, netVip, total, netTotal, "会员订单实付金额（100% 归平台）"));
        items.add(revenueItem("recharge", "星币充值", recharge, netRecharge, total, netTotal, "充值订单实付金额（100% 归平台）"));
        items.add(revenueItem("tip", "打赏收入", tip, netTip, total, netTotal, "打赏流水折算，平台分成 50%"));
        items.add(revenueItem("purchase", "单曲购买", purchase, netPurchase, total, netTotal, "收费单曲成交折算，平台分成 30%"));
        items.add(revenueItem("ad", "广告收入", ad, netAd, total, netTotal, "广告有效播放（满15秒）× 0.1 元，平台分成 50%"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("range", key);
        result.put("rangeLabel", rangeLabel(key));
        result.put("from", from.toString());
        result.put("to", LocalDate.now().toString());
        result.put("total", scaleYuan(total));
        result.put("totalNet", scaleYuan(netTotal));
        result.put("items", items);
        return result;
    }

    private BigDecimal scaleYuan(BigDecimal value) {
        return value.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private Map<String, Object> revenueItem(String key, String name, BigDecimal amount, BigDecimal netAmount,
                                            BigDecimal total, BigDecimal netTotal, String note) {
        BigDecimal percent = total.signum() == 0
                ? BigDecimal.ZERO
                : amount.multiply(BigDecimal.valueOf(100)).divide(total, 1, java.math.RoundingMode.HALF_UP);
        BigDecimal netPercent = netTotal.signum() == 0
                ? BigDecimal.ZERO
                : netAmount.multiply(BigDecimal.valueOf(100)).divide(netTotal, 1, java.math.RoundingMode.HALF_UP);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("key", key);
        item.put("name", name);
        item.put("amount", scaleYuan(amount));
        item.put("percent", percent);
        item.put("netAmount", scaleYuan(netAmount));
        item.put("netPercent", netPercent);
        item.put("note", note);
        return item;
    }

    private BigDecimal coinsToYuan(long coins) {
        return BigDecimal.valueOf(coins).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
    }

    private String normalizeRange(String range) {
        if (range == null) {
            return "7d";
        }
        String key = range.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (key) {
            case "today", "7d", "30d", "1y" -> key;
            default -> "7d";
        };
    }

    private String rangeLabel(String key) {
        return switch (key) {
            case "today" -> "今日";
            case "30d" -> "近 30 天";
            case "1y" -> "近 1 年";
            default -> "近 7 天";
        };
    }

    /** 内部临时载体，避免把可变状态放进实体 */
    private static class SystemTile {
        private String date;
        private long newUsers;
        private long activeUsers;
        private long playCount;
        private BigDecimal rechargeAmount = BigDecimal.ZERO;
        private BigDecimal vipAmount = BigDecimal.ZERO;
        private long tipCoins;
        private long purchaseCount;
    }
}
