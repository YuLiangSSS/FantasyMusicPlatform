package com.fantasy.library.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.DownloadItemVO;
import com.fantasy.library.service.DownloadService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 歌曲下载记录与离线有效期管理（SVC-03）
 */
@RestController
@RequestMapping("/api/library/downloads")
@RequiredArgsConstructor
public class DownloadController {

    private final DownloadService downloadService;

    /** 我的下载列表（含歌曲信息、过期状态、剩余有效天数） */
    @GetMapping
    public Result<List<DownloadItemVO>> list() {
        return Result.success(downloadService.list(UserContext.requireUserId()));
    }

    /** 记录一次下载（VIP 专属歌曲仅 VIP 可下载；重复下载刷新离线有效期） */
    @PostMapping("/{songId}")
    public Result<Void> download(@PathVariable Long songId,
                                 @RequestParam(required = false) String quality) {
        downloadService.download(UserContext.requireUserId(), songId, quality);
        return Result.success();
    }

    /** 删除下载记录 */
    @DeleteMapping("/{songId}")
    public Result<Void> remove(@PathVariable Long songId) {
        downloadService.remove(UserContext.requireUserId(), songId);
        return Result.success();
    }
}
