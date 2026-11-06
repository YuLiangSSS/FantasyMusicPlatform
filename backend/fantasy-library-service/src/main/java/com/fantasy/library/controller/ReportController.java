package com.fantasy.library.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.ReportCreateRequest;
import com.fantasy.library.dto.ReportHandleRequest;
import com.fantasy.library.dto.ReportVO;
import com.fantasy.library.service.ReportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 内容举报接口（SRS SOC-05 提交举报 / ADM-06 举报处理）。
 *
 * <p>举报对象支持 SONG / COMMENT / USER；提交与「我的举报」需登录，
 * 工单列表与处理仅管理员可访问（{@link UserContext#isAdmin()}）。</p>
 */
@RestController
@RequestMapping("/api/library/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    /** 提交举报 */
    @PostMapping
    public Result<ReportVO> submit(@Valid @RequestBody ReportCreateRequest request) {
        return Result.success("举报已提交，平台会尽快处理",
                reportService.submit(UserContext.requireUserId(), UserContext.getUsername(), request));
    }

    /** 我的举报记录（含处理结果） */
    @GetMapping("/mine")
    public Result<PageResult<ReportVO>> mine(@RequestParam(defaultValue = "1") int page,
                                             @RequestParam(defaultValue = "10") int size) {
        return Result.success(reportService.mine(UserContext.requireUserId(), page, size));
    }

    /** 管理员举报工单列表（status 为空查全部） */
    @GetMapping("/admin")
    public Result<PageResult<ReportVO>> adminPage(@RequestParam(required = false) String status,
                                                  @RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "10") int size) {
        requireAdmin();
        return Result.success(reportService.adminPage(status, page, size));
    }

    /** 待处理举报数量（后台导航角标） */
    @GetMapping("/admin/pending-count")
    public Result<java.util.Map<String, Long>> pendingCount() {
        requireAdmin();
        return Result.success(java.util.Map.of("count", reportService.pendingCount()));
    }

    /** 处理举报：{ action: ACCEPT | REJECT, note } */
    @PostMapping("/admin/{id}/handle")
    public Result<ReportVO> handle(@PathVariable Long id, @Valid @RequestBody ReportHandleRequest request) {
        requireAdmin();
        return Result.success("举报已处理", reportService.handle(UserContext.requireUserId(), id, request));
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
