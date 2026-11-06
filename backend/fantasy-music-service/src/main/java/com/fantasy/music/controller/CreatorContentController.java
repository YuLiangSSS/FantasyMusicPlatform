package com.fantasy.music.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.MomentCreateRequest;
import com.fantasy.music.dto.PromotionCreateRequest;
import com.fantasy.music.entity.Moment;
import com.fantasy.music.entity.PromotionApply;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.mapper.MomentMapper;
import com.fantasy.music.mapper.PromotionApplyMapper;
import com.fantasy.music.service.CreatorService;
import com.fantasy.music.service.MomentService;
import com.fantasy.music.service.PromotionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 创作者内容：动态与推广委托（SRS CRE-05 / CRE-06）。
 *
 * <p>歌手身份由登录用户推导，不接受前端传 singerId。</p>
 */
@RestController
@RequestMapping("/api/music/creator")
@RequiredArgsConstructor
public class CreatorContentController {

    private final CreatorService creatorService;
    private final MomentService momentService;
    private final PromotionService promotionService;
    private final MomentMapper momentMapper;
    private final PromotionApplyMapper promotionMapper;

    // ---------------------------------------------------------------- 动态

    /** 发布动态 */
    @PostMapping("/moments")
    public Result<Moment> publishMoment(@Valid @RequestBody MomentCreateRequest request) {
        Long userId = UserContext.requireUserId();
        return Result.success("动态已发布", momentService.publish(requireSinger(userId), userId, request));
    }

    /** 我的动态 */
    @GetMapping("/moments")
    public Result<PageResult<Moment>> myMoments(@RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "10") int size) {
        return Result.success(momentService.mine(UserContext.requireUserId(), page, size));
    }

    /** 删除自己的动态 */
    @DeleteMapping("/moments/{id}")
    public Result<Void> deleteMoment(@PathVariable Long id) {
        momentService.delete(UserContext.requireUserId(), id);
        return Result.success("动态已删除", null);
    }

    // ---------------------------------------------------------------- 推广委托

    /** 提交推广委托（扣预算） */
    @PostMapping("/promotions")
    public Result<PromotionApply> createPromotion(@Valid @RequestBody PromotionCreateRequest request) {
        Long userId = UserContext.requireUserId();
        return Result.success("推广委托已提交，等待平台审核",
                promotionService.create(requireSinger(userId), userId, request));
    }

    /** 我的推广委托 */
    @GetMapping("/promotions")
    public Result<PageResult<PromotionApply>> myPromotions(@RequestParam(defaultValue = "1") int page,
                                                           @RequestParam(defaultValue = "10") int size) {
        return Result.success(promotionService.mine(UserContext.requireUserId(), page, size));
    }

    /** 内容概览（看板副标题用）：{ moments, promotions, pendingPromotions } */
    @GetMapping("/content/summary")
    public Result<Map<String, Object>> contentSummary() {
        Long userId = UserContext.requireUserId();
        Map<String, Object> result = new LinkedHashMap<>();
        Long moments = momentMapper.selectCount(new LambdaQueryWrapper<Moment>()
                .eq(Moment::getUserId, userId).eq(Moment::getStatus, "PUBLISHED"));
        Long promotions = promotionMapper.selectCount(new LambdaQueryWrapper<PromotionApply>()
                .eq(PromotionApply::getUserId, userId));
        Long pending = promotionMapper.selectCount(new LambdaQueryWrapper<PromotionApply>()
                .eq(PromotionApply::getUserId, userId).eq(PromotionApply::getStatus, "PENDING"));
        result.put("moments", moments == null ? 0 : moments);
        result.put("promotions", promotions == null ? 0 : promotions);
        result.put("pendingPromotions", pending == null ? 0 : pending);
        return Result.success(result);
    }

    private SingerInfo requireSinger(Long userId) {
        SingerInfo singer = creatorService.mySinger(userId);
        if (singer == null) {
            throw new BizException("你还没有开通音乐人身份，请先完成认证");
        }
        return singer;
    }
}
