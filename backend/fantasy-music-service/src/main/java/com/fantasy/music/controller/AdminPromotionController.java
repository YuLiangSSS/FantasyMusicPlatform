package com.fantasy.music.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.PromotionHandleRequest;
import com.fantasy.music.entity.PromotionApply;
import com.fantasy.music.service.PromotionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 后台推广委托审核（SRS CRE-06，管理员） */
@RestController
@RequestMapping("/api/music/admin/promotions")
@RequiredArgsConstructor
public class AdminPromotionController {

    private final PromotionService promotionService;

    @GetMapping
    public Result<PageResult<PromotionApply>> list(@RequestParam(required = false) String status,
                                                   @RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "10") int size) {
        requireAdmin();
        return Result.success(promotionService.adminList(status, page, size));
    }

    /** 审核：{ action: APPROVE | REJECT, handleNote }；驳回会退还预算 */
    @PostMapping("/{id}/handle")
    public Result<PromotionApply> handle(@PathVariable Long id, @Valid @RequestBody PromotionHandleRequest request) {
        requireAdmin();
        return Result.success("审核完成",
                promotionService.handle(UserContext.requireUserId(), id, request.getAction(), request.getHandleNote()));
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
