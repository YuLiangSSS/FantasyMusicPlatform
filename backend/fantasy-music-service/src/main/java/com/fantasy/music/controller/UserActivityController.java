package com.fantasy.music.controller;

import com.fantasy.common.result.Result;
import com.fantasy.music.dto.UserActivityFeed;
import com.fantasy.music.service.UserActivityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户主页（公开）：音乐人资料 + 已发布作品 + 歌手动态。
 *
 * <p>用户主页页面本身还需配合用户服务的资料 / 社交计数与评论服务的乐评列表，
 * 由前端并行请求后合并成时间轴。</p>
 */
@RestController
@RequestMapping("/api/music/users")
@RequiredArgsConstructor
public class UserActivityController {

    private final UserActivityService userActivityService;

    /** 用户在曲库侧的公开动态：音乐人资料 / 发布新歌 / 发布动态 */
    @GetMapping("/{userId}/activities")
    public Result<UserActivityFeed> activities(@PathVariable Long userId) {
        return Result.success(userActivityService.feed(userId));
    }
}
