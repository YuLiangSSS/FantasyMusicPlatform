package com.fantasy.library.controller;

import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.LibraryStats;
import com.fantasy.library.dto.PlayHistoryRequest;
import com.fantasy.library.service.FavoriteService;
import com.fantasy.library.service.PlayHistoryService;
import com.fantasy.library.service.PlaylistService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 我的音乐：统计、播放记录上报、最近播放
 */
@RestController
@RequestMapping("/api/library")
@RequiredArgsConstructor
public class LibraryController {

    private final FavoriteService favoriteService;
    private final PlaylistService playlistService;
    private final PlayHistoryService playHistoryService;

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
}
