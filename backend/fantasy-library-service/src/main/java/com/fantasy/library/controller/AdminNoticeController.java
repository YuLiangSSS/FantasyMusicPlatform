package com.fantasy.library.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.NoticeSaveRequest;
import com.fantasy.library.entity.Notice;
import com.fantasy.library.service.NoticeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 管理员公告 / 信息推送管理（SRS ADM-04）。
 *
 * <p>支持草稿、编辑、发布与四类目标群体：ALL / USER / CREATOR / SPECIFIED（≤500 人）。</p>
 */
@RestController
@RequestMapping("/api/library/notifications/admin/notices")
@RequiredArgsConstructor
public class AdminNoticeController {

    private final NoticeService noticeService;

    @GetMapping
    public Result<PageResult<Notice>> page(@RequestParam(required = false) String status,
                                           @RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        requireAdmin();
        return Result.success(noticeService.page(status, page, size));
    }

    /** 新建公告草稿 */
    @PostMapping
    public Result<Notice> create(@Valid @RequestBody NoticeSaveRequest request) {
        requireAdmin();
        return Result.success("公告草稿已保存", noticeService.save(UserContext.requireUserId(), null, request));
    }

    /** 编辑公告草稿 */
    @PutMapping("/{id}")
    public Result<Notice> update(@PathVariable Long id, @Valid @RequestBody NoticeSaveRequest request) {
        requireAdmin();
        return Result.success("公告已更新", noticeService.save(UserContext.requireUserId(), id, request));
    }

    /** 发布公告：按目标群体投递，返回送达人数 */
    @PostMapping("/{id}/publish")
    public Result<Map<String, Object>> publish(@PathVariable Long id) {
        requireAdmin();
        int delivered = noticeService.publish(UserContext.requireUserId(), id);
        return Result.success("公告已发布", Map.of("delivered", delivered));
    }

    /** 删除草稿 */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        requireAdmin();
        noticeService.delete(id);
        return Result.success("草稿已删除", null);
    }

    /** 撤回已发布公告（SRS MSG-01）：收件箱不再展示 */
    @PostMapping("/{id}/revoke")
    public Result<Map<String, Object>> revoke(@PathVariable Long id) {
        requireAdmin();
        int removed = noticeService.revoke(UserContext.requireUserId(), id);
        return Result.success("公告已撤回", Map.of("removed", removed));
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
