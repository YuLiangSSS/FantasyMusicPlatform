package com.fantasy.library.controller;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.DislikeState;
import com.fantasy.library.service.DislikeService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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

    @Value("${fantasy.internal.key:}")
    private String internalKey;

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

    /** 屏蔽列表（SRS PL-02）：展示被屏蔽歌曲详情，支持撤销 */
    @GetMapping("/blocked")
    public Result<List<com.fantasy.library.dto.DislikeItemVO>> blocked() {
        return Result.success(dislikeService.blockedList(UserContext.requireUserId()));
    }

    /**
     * 内部接口（SRS PLAY-01）：供 music-service 检索时排除「不感兴趣」歌曲。
     * 通过 X-Internal-Key 校验，userId 由调用方显式传入（内部 Feign 不受网关身份头约束）。
     */
    @GetMapping("/internal/ids")
    public Result<List<Long>> internalIds(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestParam("userId") Long userId) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        return Result.success(dislikeService.songIds(userId));
    }
}
