package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.user.entity.RechargePromotion;
import com.fantasy.user.service.RechargePromotionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 充值赠送活动（SRS VIP-01）。
 *
 * <p>前台只读当前生效活动；后台可增删改与上下架。管理员权限由网关拦截。</p>
 */
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class RechargePromotionController {

    private final RechargePromotionService promotionService;

    /** 前台：当前生效的充值赠送活动 */
    @GetMapping("/wallet/recharge/promotions")
    public Result<List<RechargePromotion>> active() {
        return Result.success(promotionService.activePromotions());
    }

    /** 后台：全部活动 */
    @GetMapping("/admin/recharge-promotions")
    public Result<List<RechargePromotion>> all() {
        return Result.success(promotionService.listAll());
    }

    /** 后台：新建 / 编辑 */
    @PostMapping("/admin/recharge-promotions")
    public Result<RechargePromotion> save(@RequestBody RechargePromotion request) {
        return Result.success("活动已保存", promotionService.save(request));
    }

    /** 后台：启用 / 停用 */
    @PostMapping("/admin/recharge-promotions/{id}/toggle")
    public Result<Void> toggle(@PathVariable Long id, @RequestParam boolean enabled) {
        promotionService.toggle(id, enabled);
        return Result.success();
    }

    /** 后台：删除 */
    @DeleteMapping("/admin/recharge-promotions/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        promotionService.delete(id);
        return Result.success();
    }
}
