package com.fantasy.user.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 平台经营数据看板（SRS ADM-01，管理员）。
 *
 * <p>返回今日指标、累计指标、近 7 天趋势、内容与工单待办、近 7 天热门歌曲。</p>
 */
@RestController
@RequestMapping("/api/user/admin/dashboard")
@RequiredArgsConstructor
public class AdminDashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    public Result<Map<String, Object>> overview(@RequestParam(defaultValue = "7") int days) {
        requireAdmin();
        return Result.success(dashboardService.overview(days));
    }

    /** 手动刷新今日快照 */
    @PostMapping("/refresh")
    public Result<Map<String, Object>> refresh() {
        requireAdmin();
        return Result.success("今日快照已刷新", dashboardService.refreshToday());
    }

    /** 收入构成：区间 today / 7d / 30d / 1y，返回各收入类别金额与占比 */
    @GetMapping("/revenue")
    public Result<Map<String, Object>> revenue(@RequestParam(defaultValue = "7d") String range) {
        requireAdmin();
        return Result.success(dashboardService.revenueComposition(range));
    }

    /** 播放质量：总播放 / 有效播放（≥30s）/ 完播与比率，days 支持 7/30/90 */
    @GetMapping("/play-quality")
    public Result<Map<String, Object>> playQuality(@RequestParam(defaultValue = "7") int days) {
        requireAdmin();
        return Result.success(dashboardService.playQuality(days));
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
