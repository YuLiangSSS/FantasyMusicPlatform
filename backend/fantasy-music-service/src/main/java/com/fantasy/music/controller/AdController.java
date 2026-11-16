package com.fantasy.music.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.AdExitRequest;
import com.fantasy.music.dto.AdUnlockRequest;
import com.fantasy.music.service.AdService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 看广告免费听（SRS VIP-05）。
 *
 * <p>{@code GET /api/music/ads/next} 与 {@code GET /api/music/ads/list} 公开（未登录也能看到广告），
 * {@code POST /api/music/ads/unlock} 需要登录。</p>
 */
@RestController
@RequestMapping("/api/music/ads")
@RequiredArgsConstructor
public class AdController {

    private final AdService adService;

    /** 取一条启用的广告（播放页展示） */
    @GetMapping("/next")
    public Result<Map<String, Object>> next() {
        return Result.success(adService.nextAd());
    }

    /** 首页展示用：当前可投放的广告列表（未登录也可查看） */
    @GetMapping("/list")
    public Result<List<Map<String, Object>>> list() {
        return Result.success(adService.activeAds());
    }

    /** 当前用户对某首歌的广告解锁状态（登录后调用） */
    @GetMapping("/unlocked")
    public Result<Map<String, Object>> unlocked(@RequestParam Long songId) {
        return Result.success(adService.unlockInfo(UserContext.getUserId(), songId));
    }

    /** 看完广告解锁单曲（≥15 秒，1 小时有效，同歌每天 3 次） */
    @PostMapping("/unlock")
    public Result<Map<String, Object>> unlock(@Valid @RequestBody AdUnlockRequest request) {
        return Result.success("已解锁，可畅听 1 小时", adService.unlock(UserContext.requireUserId(), request));
    }

    /** 广告点击上报（用于 CTR 统计；点击跳转前调用） */
    @PostMapping("/click")
    public Result<Map<String, Object>> click(@RequestBody AdExitRequest request) {
        return Result.success(adService.recordClick(UserContext.requireUserId(), request.getAdId(), request.getSongId()));
    }

    /** 中途退出广告上报：未满 15 秒只记尝试，满 15 秒计一次有效播放 */
    @PostMapping("/exit")
    public Result<Map<String, Object>> exit(@RequestBody AdExitRequest request) {
        return Result.success(adService.recordExit(UserContext.requireUserId(), request.getAdId(),
                request.getSongId(), request.getWatchedSeconds() == null ? 0 : request.getWatchedSeconds()));
    }
}
