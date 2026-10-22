package com.fantasy.library.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.GuessLikeResult;
import com.fantasy.library.service.RecommendService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 推荐接口：猜你喜欢
 */
@RestController
@RequestMapping("/api/library/recommend")
@RequiredArgsConstructor
public class RecommendController {

    private final RecommendService recommendService;

    /**
     * 猜你喜欢（需登录）
     *
     * @param page    批次页码，翻页即「换一批」，超出后自动回到第 1 批
     * @param size    每批数量
     * @param refresh true 时忽略 Redis 缓存重新计算
     */
    @GetMapping("/guess")
    public Result<GuessLikeResult> guessLike(@RequestParam(defaultValue = "1") int page,
                                             @RequestParam(defaultValue = "8") int size,
                                             @RequestParam(defaultValue = "false") boolean refresh) {
        return Result.success(recommendService.guessLike(UserContext.requireUserId(), page, size, refresh));
    }
}
