package com.fantasy.library.service;

import com.fantasy.library.dto.AchievementVO;
import com.fantasy.library.dto.WeeklyReportVO;

import java.util.List;

/**
 * 听歌报告与成就（SRS REC-03 / REC-04）。
 *
 * <p>与内容举报的 {@link ReportService} 是两件事：这里只做收听数据聚合与成就判定。</p>
 */
public interface ListeningReportService {

    /** 最近 7 天听歌周报 */
    WeeklyReportVO weekly(Long userId);

    /** 成就墙（达标自动解锁） */
    List<AchievementVO> achievements(Long userId);
}
