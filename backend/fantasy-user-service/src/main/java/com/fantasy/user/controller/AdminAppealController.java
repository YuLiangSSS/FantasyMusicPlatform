package com.fantasy.user.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.dto.AppealHandleRequest;
import com.fantasy.user.dto.AppealVO;
import com.fantasy.user.dto.BanRequest;
import com.fantasy.user.service.AppealService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 管理员侧封禁申诉 / 封禁管理接口
 */
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class AdminAppealController {

    private final AppealService appealService;

    /** 管理员分页查看申诉（status 过滤：PENDING/APPROVED/REJECTED） */
    @GetMapping("/appeals/admin")
    public Result<PageResult<AppealVO>> adminPage(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        requireAdmin();
        return Result.success(appealService.adminPage(status, page, size));
    }

    /** 待处理申诉数量（管理员待办徽标） */
    @GetMapping("/appeals/admin/pending-count")
    public Result<Map<String, Long>> pendingCount() {
        requireAdmin();
        Map<String, Long> data = new HashMap<>();
        data.put("count", appealService.pendingCount());
        return Result.success(data);
    }

    /** 处理申诉：通过则解封，驳回则附驳回理由 */
    @PostMapping("/appeals/{id}/handle")
    public Result<AppealVO> handle(@PathVariable Long id, @Valid @RequestBody AppealHandleRequest request) {
        requireAdmin();
        return Result.success("处理完成", appealService.handle(id, UserContext.requireUserId(), request));
    }

    /** 封禁用户（days=0 或 null 表示永久封禁） */
    @PostMapping("/admin/ban")
    public Result<Void> ban(@Valid @RequestBody BanRequest request) {
        requireAdmin();
        appealService.ban(request.getUserId(), request);
        return Result.success("用户已被封禁", null);
    }

    /** 解封用户 */
    @PostMapping("/admin/{id}/unban")
    public Result<Void> unban(@PathVariable Long id) {
        requireAdmin();
        appealService.unban(id);
        return Result.success("用户已解封", null);
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
