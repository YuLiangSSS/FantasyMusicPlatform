package com.fantasy.user.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.dto.AdminUserVO;
import com.fantasy.user.entity.AuditLog;
import com.fantasy.user.service.AuditLogService;
import com.fantasy.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台用户管理接口（运营管理后台）
 */
@RestController
@RequestMapping("/api/user/admin")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserService userService;
    private final AuditLogService auditLogService;

    /** 分页查询用户：keyword 模糊匹配用户名/昵称，status 过滤（NORMAL/BANNED/PERMANENT_BANNED） */
    @GetMapping("/users")
    public Result<PageResult<AdminUserVO>> users(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return Result.success(userService.adminPageUsers(keyword, status, page, size));
    }

    /** 审计日志分页（SVC-01 后台操作留痕查询），action 可选过滤 */
    @GetMapping("/audit-logs")
    public Result<PageResult<AuditLog>> auditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return Result.success(auditLogService.page(
                page == null ? 1 : page, size == null ? 20 : size, action));
    }
}
