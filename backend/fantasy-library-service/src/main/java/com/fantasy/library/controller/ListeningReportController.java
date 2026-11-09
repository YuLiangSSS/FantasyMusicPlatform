package com.fantasy.library.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.AchievementVO;
import com.fantasy.library.dto.WeeklyReportVO;
import com.fantasy.library.service.ListeningReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 听歌报告与成就（SRS REC-03 / REC-04）。
 *
 * <p>注意与内容举报的 {@code ReportController}（/api/library/reports）区分：
 * 这里提供的是「我的收听数据」，都需要登录，只针对当前用户。</p>
 */
@RestController
@RequestMapping("/api/library")
@RequiredArgsConstructor
public class ListeningReportController {

    private final ListeningReportService listeningReportService;

    /** 最近 7 天听歌周报：时长、播放次数、曲风 / 歌手 / 歌曲 Top、每日分布 */
    @GetMapping("/report/weekly")
    public Result<WeeklyReportVO> weekly() {
        return Result.success(listeningReportService.weekly(UserContext.requireUserId()));
    }

    /** 往期周报（SVC-10：周报快照，按周倒序） */
    @GetMapping("/report/history")
    public Result<List<Map<String, Object>>> history(@RequestParam(defaultValue = "8") int limit) {
        return Result.success(listeningReportService.history(UserContext.requireUserId(), limit));
    }

    /** 成就墙：全部成就 + 进度 + 是否解锁（达标自动解锁） */
    @GetMapping("/achievements")
    public Result<List<AchievementVO>> achievements() {
        return Result.success(listeningReportService.achievements(UserContext.requireUserId()));
    }
}