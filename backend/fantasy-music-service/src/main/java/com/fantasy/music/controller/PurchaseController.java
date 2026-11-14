package com.fantasy.music.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.service.SongPurchaseService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 收费单曲购买（SRS VIP-03）。
 *
 * <p>需要登录：网关把 {@code /api/music/purchase/**} 之外的音乐接口按公开处理，
 * 这里必须带登录态才能拿到 {@code UserContext}。</p>
 */
@RestController
@RequestMapping("/api/music/purchase")
@RequiredArgsConstructor
public class PurchaseController {

    private final SongPurchaseService purchaseService;

    /** 购买收费单曲（已购直接返回 owned=true，不重复扣费） */
    @PostMapping("/{songId}")
    public Result<Map<String, Object>> purchase(@PathVariable Long songId) {
        return Result.success("购买成功", purchaseService.purchase(UserContext.requireUserId(), songId));
    }

    /** 我的付费曲目库（SRS VIP-03）：已购单曲列表，按购买时间倒序 */
    @GetMapping("/mine")
    public Result<List<Map<String, Object>>> mine() {
        return Result.success(purchaseService.mine(UserContext.requireUserId()));
    }
    /** 我在这些歌曲里已购买的（前端一次取回列表已购状态） */
    @GetMapping("/owned")
    public Result<List<Long>> owned(@RequestParam List<Long> ids) {
        return Result.success(purchaseService.ownedSongIds(UserContext.requireUserId(), ids));
    }
}
