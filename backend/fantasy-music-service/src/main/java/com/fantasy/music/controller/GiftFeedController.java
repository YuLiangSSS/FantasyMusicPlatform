package com.fantasy.music.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.service.TipService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 送礼播报（公开，SRS SET-01）。
 *
 * <p>打赏发生后其他访客也能在歌手主页 / 首页看到「谁送了什么礼物」，
 * 只有歌手本人可以回复感谢（回复接口在 {@link TipController}，其他人 403）。</p>
 */
@RestController
@RequestMapping("/api/music/gifts")
@RequiredArgsConstructor
public class GiftFeedController {

    private final TipService tipService;

    /** 最近送礼播报：singerId 可选（不传为全站），limit 默认 20 */
    @GetMapping("/feed")
    public Result<List<Map<String, Object>>> feed(@RequestParam(required = false) Long singerId,
                                                  @RequestParam(defaultValue = "20") int limit) {
        return Result.success(tipService.feed(singerId, limit, UserContext.getUserId()));
    }
}
