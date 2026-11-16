package com.fantasy.music.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.AdSaveRequest;
import com.fantasy.music.entity.AdMaterial;
import com.fantasy.music.service.AdService;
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

/** 后台广告投放（SRS ADM-05，管理员） */
@RestController
@RequestMapping("/api/music/admin/ads")
@RequiredArgsConstructor
public class AdminAdController {

    private final AdService adService;

    @GetMapping
    public Result<PageResult<AdMaterial>> list(@RequestParam(required = false) String status,
                                               @RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "10") int size) {
        requireAdmin();
        return Result.success(adService.adminList(status, page, size));
    }

    @PostMapping
    public Result<AdMaterial> create(@Valid @RequestBody AdSaveRequest request) {
        requireAdmin();
        return Result.success("广告已创建", adService.create(UserContext.requireUserId(), request));
    }

    @PutMapping("/{id}")
    public Result<AdMaterial> update(@PathVariable Long id, @Valid @RequestBody AdSaveRequest request) {
        requireAdmin();
        return Result.success("广告已更新", adService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        requireAdmin();
        adService.delete(id);
        return Result.success("广告已删除", null);
    }

    /** 启用 / 停用 */
    @PostMapping("/{id}/status")
    public Result<AdMaterial> toggle(@PathVariable Long id, @RequestParam String status) {
        requireAdmin();
        return Result.success("状态已更新", adService.toggleStatus(id, status));
    }

    /** 广告数据面板：每条广告本周/累计有效播放（满 15 秒）、尝试次数、平均观看、完播率 */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        requireAdmin();
        return Result.success(adService.stats());
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
