package com.fantasy.library.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.ClickRequest;
import com.fantasy.library.dto.ExposureRequest;
import com.fantasy.library.dto.GuessLikeResult;
import com.fantasy.library.service.PreferenceService;
import com.fantasy.library.service.RecommendFeedbackService;
import com.fantasy.library.service.RecommendService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 推荐接口：猜你喜欢 + 效果回写（SVC-10）
 */
@RestController
@RequestMapping("/api/library/recommend")
@RequiredArgsConstructor
public class RecommendController {

    private final RecommendService recommendService;
    private final RecommendFeedbackService feedbackService;
    private final PreferenceService preferenceService;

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

    // ---------------------------------------------------------------- SVC-10 效果回写

    /** 曝光上报：展示一批推荐时调用，返回 batchId */
    @PostMapping("/exposure")
    public Result<Map<String, Object>> exposure(@Valid @RequestBody ExposureRequest request) {
        return Result.success(feedbackService.expose(UserContext.requireUserId(),
                request.getSongIds(), request.getScene()));
    }

    /** 点击/播放上报：把对应曝光记录标记为已点击 */
    @PostMapping("/click")
    public Result<Map<String, Object>> click(@Valid @RequestBody ClickRequest request) {
        return Result.success(feedbackService.click(UserContext.requireUserId(),
                request.getSongId(), request.getScene(), request.getBatchId()));
    }

    /** 推荐效果统计（管理员）：曝光 / 点击 / CTR / 单曲明细 */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats(@RequestParam(defaultValue = "7") int days) {
        if (!UserContext.isAdmin()) {
            throw BizException.of(ErrorCode.FORBIDDEN);
        }
        return Result.success(feedbackService.stats(days));
    }

    /** 我的偏好（SVC-10 用户偏好计算） */
    @GetMapping("/preference")
    public Result<Map<String, Object>> preference() {
        return Result.success(preferenceService.summary(UserContext.requireUserId()));
    }
}
