package com.fantasy.library.service;

import com.fantasy.library.dto.AchievementVO;
import com.fantasy.library.dto.WeeklyReportVO;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 听歌报告与成就（SRS REC-03 / REC-04）。
 *
 * <p>与内容举报的 {@link ReportService} 是两件事：这里只做收听数据聚合与成就判定。</p>
 */
public interface ListeningReportService {

    /** 最近 7 天听歌周报（滚动窗口，展示用，不落库） */
    WeeklyReportVO weekly(Long userId);

    /** 生成并落库某个自然周（周一起）的周报快照；定时任务与往期补算共用 */
    WeeklyReportVO snapshotWeek(Long userId, LocalDate weekStart);

    /** 往期周报（按自然周倒序，最多 limit 条） */
    List<Map<String, Object>> history(Long userId, int limit);

    /** 成就墙（达标自动解锁） */
    List<AchievementVO> achievements(Long userId);
}
