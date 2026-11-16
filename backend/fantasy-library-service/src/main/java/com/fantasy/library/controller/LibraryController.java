package com.fantasy.library.controller;

import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.LibraryStats;
import com.fantasy.library.dto.PlayHistoryRequest;
import com.fantasy.library.dto.PlayProgressRequest;
import com.fantasy.library.entity.PlayProgress;
import com.fantasy.library.service.FavoriteService;
import com.fantasy.library.service.PlayHistoryService;
import com.fantasy.library.service.PlayProgressService;
import com.fantasy.library.service.PlaylistService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 我的音乐：统计、播放记录上报、最近播放、播放进度持久化
 */
@RestController
@RequestMapping("/api/library")
@RequiredArgsConstructor
public class LibraryController {

    private final FavoriteService favoriteService;
    private final PlaylistService playlistService;
    private final PlayHistoryService playHistoryService;
    private final PlayProgressService playProgressService;

    @GetMapping("/stats")
    public Result<LibraryStats> stats() {
        Long userId = UserContext.requireUserId();
        LibraryStats stats = new LibraryStats();
        stats.setFavoriteCount(favoriteService.count(userId));
        stats.setPlaylistCount(playlistService.list(userId).size());
        stats.setPlaylistSongCount(playlistService.list(userId).stream()
                .mapToLong(p -> p.getSongCount() == null ? 0 : p.getSongCount()).sum());
        return Result.success(stats);
    }

    /** 播放埋点（用于最近播放 & 后续推荐算法） */
    @PostMapping("/history")
    public Result<Void> record(@Valid @RequestBody PlayHistoryRequest request) {
        playHistoryService.record(UserContext.requireUserId(), request);
        return Result.success();
    }

    @GetMapping("/history/recent")
    public Result<List<SongVO>> recent(@RequestParam(defaultValue = "20") int limit) {
        return Result.success(playHistoryService.recent(UserContext.requireUserId(), limit));
    }

    /** 播放历史分页（SRS PLAY-06）：可按时间范围、是否听完筛选 */
    @GetMapping("/history")
    public Result<com.fantasy.common.result.PageResult<com.fantasy.library.dto.PlayHistoryItemVO>> history(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) Boolean completed) {
        return Result.success(playHistoryService.page(UserContext.requireUserId(), page, size, fromDate, toDate, completed));
    }

    /** 删除单条播放历史 */
    @org.springframework.web.bind.annotation.DeleteMapping("/history/{id}")
    public Result<Void> deleteHistory(@PathVariable Long id) {
        playHistoryService.delete(UserContext.requireUserId(), id);
        return Result.success("已删除", null);
    }

    /** 清空播放历史 */
    @org.springframework.web.bind.annotation.DeleteMapping("/history")
    public Result<java.util.Map<String, Object>> clearHistory() {
        int removed = playHistoryService.clear(UserContext.requireUserId());
        return Result.success("已清空播放历史", java.util.Map.of("removed", removed));
    }

    /** 播放进度持久化（SVC-03）：保存/更新当前播放位置（每用户每歌一条） */
    @PutMapping("/progress")
    public Result<Void> saveProgress(@Valid @RequestBody PlayProgressRequest request) {
        playProgressService.save(UserContext.requireUserId(), request);
        return Result.success();
    }

    /** 最近一次播放进度（续播入口），没有记录返回 null */
    @GetMapping("/progress")
    public Result<PlayProgress> latestProgress() {
        return Result.success(playProgressService.latest(UserContext.requireUserId()));
    }

    /** 指定歌曲的播放进度（切回同一首歌时恢复），没有记录返回 null */
    @GetMapping("/progress/{songId}")
    public Result<PlayProgress> songProgress(@PathVariable Long songId) {
        return Result.success(playProgressService.ofSong(UserContext.requireUserId(), songId));
    }
}
