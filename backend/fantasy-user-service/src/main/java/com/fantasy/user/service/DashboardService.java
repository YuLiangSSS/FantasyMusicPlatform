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
