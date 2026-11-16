package com.fantasy.library.controller;

import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.FavoriteState;
import com.fantasy.library.service.FavoriteService;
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
 * 收藏音乐接口
 */
@RestController
@RequestMapping("/api/library/favorites")
@RequiredArgsConstructor
public class FavoriteController {

    private final FavoriteService favoriteService;

    /** 收藏 / 取消收藏（切换） */
    @PostMapping("/{songId}/toggle")
    public Result<FavoriteState> toggle(@PathVariable Long songId,
                                        @RequestParam(required = false) String sourceScene) {
        return Result.success(favoriteService.toggle(UserContext.requireUserId(), songId, sourceScene));
    }

    @PostMapping("/{songId}")
    public Result<FavoriteState> favorite(@PathVariable Long songId,
                                          @RequestParam(required = false) String sourceScene) {
        return Result.success(favoriteService.favorite(UserContext.requireUserId(), songId, sourceScene));
    }

    @DeleteMapping("/{songId}")
    public Result<FavoriteState> unfavorite(@PathVariable Long songId) {
        return Result.success(favoriteService.unfavorite(UserContext.requireUserId(), songId));
    }

    @GetMapping
    public Result<PageResult<SongVO>> list(@RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return Result.success(favoriteService.list(UserContext.requireUserId(), page, size));
    }

    /** 仅返回收藏的歌曲 ID，用于列表页红心状态标记 */
    @GetMapping("/ids")
    public Result<List<Long>> ids() {
        return Result.success(favoriteService.ids(UserContext.requireUserId()));
    }
}
