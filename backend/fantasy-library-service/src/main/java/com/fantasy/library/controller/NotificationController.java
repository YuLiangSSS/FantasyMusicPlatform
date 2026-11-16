package com.fantasy.library.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.AnnouncementCreateRequest;
import com.fantasy.library.dto.AdminTodoCountVO;
import com.fantasy.library.dto.NotificationCountsVO;
import com.fantasy.library.dto.NotificationVO;
import com.fantasy.library.client.UserGateway;
import com.fantasy.library.service.NotificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 消息通知中心接口（全部需登录）
 */
@RestController
@RequestMapping("/api/library/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final UserGateway userGateway;

    /** 未读消息数量（铃铛红点：total；消息中心 Tab 角标：interact / system） */
    @GetMapping("/unread-count")
    public Result<NotificationCountsVO> unreadCounts() {
        return Result.success(notificationService.unreadCounts(UserContext.requireUserId()));
    }

    /** 分页获取消息列表（category：interact=互动 / system=系统通知，空=全部） */
    @GetMapping
    public Result<PageResult<NotificationVO>> page(
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.success(notificationService.page(UserContext.requireUserId(), category, page, size));
    }

    /** 标记单条消息为已读 */
    @PostMapping("/{id}/read")
    public Result<Void> markRead(@PathVariable Long id) {
        notificationService.markRead(UserContext.requireUserId(), id);
        return Result.success("已标记为已读", null);
    }

    /** 全部标记为已读（可按 category 限定） */
    @PostMapping("/read-all")
    public Result<Void> markAllRead(@RequestParam(required = false) String category) {
        notificationService.markAllRead(UserContext.requireUserId(), category);
        return Result.success("已全部标记为已读", null);
    }

    /** 删除自己的一条消息（逻辑删除） */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        notificationService.delete(UserContext.requireUserId(), id);
        return Result.success("消息已删除", null);
    }

    /** 撤回消息（发送者 2 分钟内可撤回，管理员可撤回任意消息） */
    @PostMapping("/{id}/recall")
    public Result<Void> recall(@PathVariable Long id) {
        notificationService.recall(UserContext.requireUserId(), id, UserContext.isAdmin());
        return Result.success("消息已撤回", null);
    }

    /** 当前用户的有效期内平台公告 */
    @GetMapping("/announcements")
    public Result<List<NotificationVO>> announcements() {
        return Result.success(notificationService.validAnnouncements(UserContext.requireUserId()));
    }

    /** 管理员发布公告（可设置有效期天数，0/null 表示长期有效） */
    @PostMapping("/announcements")
    public Result<Map<String, Object>> publishAnnouncement(@Valid @RequestBody AnnouncementCreateRequest request) {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        int delivered = notificationService.publishAnnouncement(UserContext.requireUserId(), request);
        // 审计留痕（SVC-01）：公告发布写入后台操作审计日志，尽力而为不影响主流程
        userGateway.recordAudit("PUBLISH_ANNOUNCEMENT", "NOTICE", null,
                "发布公告《" + request.getTitle() + "》，送达 " + delivered + " 人");
        return Result.success("公告已发布", Map.of("delivered", delivered));
    }

    /** 管理员待办列表（申诉工单；onlyUnread=true 只看待办未读） */
    @GetMapping("/admin/todos")
    public Result<PageResult<NotificationVO>> adminTodos(
            @RequestParam(defaultValue = "false") boolean onlyUnread,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return Result.success(notificationService.adminTodos(UserContext.requireUserId(), onlyUnread, page, size));
    }

    /** 管理员待办数量（后台导航红点：{ total, unread }） */
    @GetMapping("/admin/todo-count")
    public Result<AdminTodoCountVO> adminTodoCount() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return Result.success(notificationService.adminTodoCount(UserContext.requireUserId()));
    }
}
