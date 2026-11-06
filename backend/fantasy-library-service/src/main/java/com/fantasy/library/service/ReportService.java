package com.fantasy.library.service;

import com.fantasy.common.result.PageResult;
import com.fantasy.library.dto.ReportCreateRequest;
import com.fantasy.library.dto.ReportHandleRequest;
import com.fantasy.library.dto.ReportVO;

/**
 * 内容举报服务（SRS SOC-05 提交举报、ADM-06 举报处理）。
 *
 * <p>举报覆盖歌曲 / 评论 / 用户三类对象；提交后进入 PENDING 工单，
 * 管理员受理或驳回后给举报人发站内通知反馈结果。</p>
 */
public interface ReportService {

    /** 提交举报 */
    ReportVO submit(Long userId, String username, ReportCreateRequest request);

    /** 我的举报记录（含处理结果） */
    PageResult<ReportVO> mine(Long userId, int page, int size);

    /** 管理员举报工单分页（status 为空查全部） */
    PageResult<ReportVO> adminPage(String status, int page, int size);

    /** 待处理举报数量（后台导航角标） */
    long pendingCount();

    /** 处理举报：ACCEPT 受理 / REJECT 驳回，并通知举报人 */
    ReportVO handle(Long adminId, Long reportId, ReportHandleRequest request);
}
