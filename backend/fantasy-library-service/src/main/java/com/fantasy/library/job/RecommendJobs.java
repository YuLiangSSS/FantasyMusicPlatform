package com.fantasy.library.job;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fantasy.library.entity.PlayHistory;
import com.fantasy.library.mapper.PlayHistoryMapper;
import com.fantasy.library.service.ListeningReportService;
import com.fantasy.library.service.PreferenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 推荐与报告的定时任务（SVC-10）。
 *
 * <p>之前偏好与周报都只在请求时现算，无法沉淀；这里按天/按周把结果写进
 * {@code rec_user_preference} 与 {@code rec_listen_report}，历史可查、成本可控。</p>
 *
 * <p>可用 {@code fantasy.recommend.jobs.enabled=false} 关闭，默认开启；
 * 单次最多处理 300 个活跃用户，避免演示机被拖慢。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "fantasy.recommend.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class RecommendJobs {

    private static final int MAX_USERS = 300;

    private final PlayHistoryMapper playHistoryMapper;
    private final PreferenceService preferenceService;
    private final ListeningReportService listeningReportService;

    /** 每天 03:20 重算近 30 天有播放行为用户的偏好 */
    @Scheduled(cron = "${fantasy.recommend.preference-cron:0 20 3 * * *}")
    public void refreshPreferences() {
        LocalDateTime from = LocalDate.now().minusDays(30).atStartOfDay();
        List<Long> users = activeUsers(from);
        int ok = 0;
        for (Long userId : users) {
            try {
                preferenceService.refresh(userId);
                ok++;
            } catch (Exception e) {
                log.warn("[偏好任务] 用户 {} 重算失败：{}", userId, e.getMessage());
            }
        }
        if (!users.isEmpty()) {
            log.info("[偏好任务] 完成：活跃用户 {} 个，成功 {} 个", users.size(), ok);
        }
    }

    /** 每周一 04:10 为近 7 天有播放的用户生成周报快照 */
    @Scheduled(cron = "${fantasy.recommend.report-cron:0 10 4 * * MON}")
    public void snapshotWeeklyReports() {
        LocalDateTime from = LocalDate.now().minusDays(7).atStartOfDay();
        List<Long> users = activeUsers(from);
        int ok = 0;
        for (Long userId : users) {
            try {
                listeningReportService.weekly(userId);
                ok++;
            } catch (Exception e) {
                log.warn("[周报任务] 用户 {} 快照失败：{}", userId, e.getMessage());
            }
        }
        if (!users.isEmpty()) {
            log.info("[周报任务] 完成：活跃用户 {} 个，成功 {} 个", users.size(), ok);
        }
    }

    private List<Long> activeUsers(LocalDateTime from) {
        List<Object> ids = playHistoryMapper.selectObjs(new QueryWrapper<PlayHistory>()
                .select("DISTINCT user_id")
                .ge("create_time", from)
                .last("limit " + MAX_USERS));
        return ids.stream()
                .filter(Objects::nonNull)
                .map(id -> ((Number) id).longValue())
                .toList();
    }
}
