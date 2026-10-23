package com.fantasy.library.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.DislikeState;
import com.fantasy.library.service.DislikeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 不感兴趣（负反馈）接口
 */
@RestController
@RequestMapping("/api/library/dislikes")
@RequiredArgsConstructor
public class DislikeController {

    private final DislikeService dislikeService;

    /** 对歌曲点「不感兴趣」 */
    @PostMapping("/{songId}")
    public Result<DislikeState> dislike(@PathVariable Long songId) {
        return Result.success("已减少此类推荐",
                dislikeService.dislike(UserContext.requireUserId(), songId));
    }

    /** 撤销不感兴趣 */
    @DeleteMapping("/{songId}")
    public Result<DislikeState> undo(@PathVariable Long songId) {
        return Result.success("已撤销",
                dislikeService.undo(UserContext.requireUserId(), songId));
    }

    /** 不感兴趣的歌曲 ID 列表 */
    @GetMapping("/ids")
    public Result<List<Long>> ids() {
        return Result.success(dislikeService.songIds(UserContext.requireUserId()));
    }
}
