package com.fantasy.music.controller;

import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.TipCreateRequest;
import com.fantasy.music.service.TipService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 打赏歌手（SRS SET-01）。
 *
 * <p>需要登录：网关把 {@code /api/music/tips/**} 视为需要身份的接口。</p>
 */
@RestController
@RequestMapping("/api/music/tips")
@RequiredArgsConstructor
public class TipController {

    private final TipService tipService;

    /** 打赏歌手（星币扣费由 user-service 钱包完成） */
    @PostMapping
    public Result<Map<String, Object>> tip(@Valid @RequestBody TipCreateRequest request) {
        return Result.success("打赏成功，感谢你的支持", tipService.tip(UserContext.requireUserId(), request));
    }

    /** 歌手累计打赏（公开：歌手主页展示人气） */
    @GetMapping("/summary")
    public Result<Map<String, Object>> summary(@RequestParam Long singerId) {
        return Result.success(tipService.summary(singerId));
    }

    /** 我打赏过的记录 */
    @GetMapping("/mine")
    public Result<PageResult<Map<String, Object>>> mine(@RequestParam(defaultValue = "1") int page,
                                                        @RequestParam(defaultValue = "10") int size) {
        return Result.success(tipService.mine(UserContext.requireUserId(), page, size));
    }

    /** 歌手本人回复感谢（1~500 字，SRS SET-01 送礼播报）：送礼人与访客调用返回 403 */
    @PostMapping("/{id}/reply")
    public Result<Map<String, Object>> reply(@PathVariable Long id, @RequestBody(required = false) ReplyRequest request) {
        return Result.success("感谢已发送", tipService.reply(UserContext.requireUserId(), id,
                request == null ? null : request.getContent()));
    }

    /** 感谢回复内容 */
    @lombok.Data
    public static class ReplyRequest {
        private String content;
    }
}
