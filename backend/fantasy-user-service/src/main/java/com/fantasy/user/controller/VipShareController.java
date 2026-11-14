package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.entity.VipPlan;
import com.fantasy.user.mapper.VipPlanMapper;
import com.fantasy.user.service.VipShareService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 会员套餐上下架 + 亲密关系共享会员（SRS VIP-02）。
 */
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class VipShareController {

    private final VipShareService vipShareService;
    private final VipPlanMapper vipPlanMapper;

    /* ------------------------- 亲密关系会员 ------------------------- */

    /** 我的共享状态（发出的邀请 + 接受的共享） */
    @GetMapping("/vip/share")
    public Result<Map<String, Object>> mine() {
        return Result.success(vipShareService.myShares(UserContext.requireUserId()));
    }

    /** 生成邀请码（仅生效中的会员） */
    @PostMapping("/vip/share/invite")
    public Result<Map<String, Object>> invite() {
        return Result.success("邀请码已生成", vipShareService.invite(UserContext.requireUserId()));
    }

    /** 用邀请码接受共享 */
    @PostMapping("/vip/share/accept")
    public Result<Map<String, Object>> accept(@RequestBody AcceptRequest request) {
        return Result.success("已接受共享会员", vipShareService.accept(UserContext.requireUserId(), request.getCode()));
    }

    /** 撤销我发出的共享 */
    @PostMapping("/vip/share/{id}/revoke")
    public Result<Void> revoke(@PathVariable Long id) {
        vipShareService.revoke(UserContext.requireUserId(), id);
        return Result.success();
    }

    /* ------------------------- 套餐上下架 ------------------------- */

    /** 后台：全部套餐（含已下架） */
    @GetMapping("/admin/vip/plans")
    public Result<List<VipPlan>> allPlans() {
        return Result.success(vipPlanMapper.selectList(null));
    }

    /** 后台：上架 / 下架 */
    @PostMapping("/admin/vip/plans/{id}/toggle")
    public Result<Void> toggle(@PathVariable Long id, @RequestParam boolean enabled) {
        VipPlan plan = vipPlanMapper.selectById(id);
        if (plan == null) {
            return Result.error(404, "套餐不存在");
        }
        plan.setEnabled(enabled ? 1 : 0);
        vipPlanMapper.updateById(plan);
        return Result.success();
    }

    /** 后台：改价 / 改角标 / 排序 */
    @PostMapping("/admin/vip/plans/{id}")
    public Result<VipPlan> update(@PathVariable Long id, @RequestBody VipPlan request) {
        VipPlan plan = vipPlanMapper.selectById(id);
        if (plan == null) {
            return Result.error(404, "套餐不存在");
        }
        if (request.getPrice() != null) {
            plan.setPrice(request.getPrice());
        }
        if (request.getBadge() != null) {
            plan.setBadge(request.getBadge());
        }
        if (request.getSort() != null) {
            plan.setSort(request.getSort());
        }
        vipPlanMapper.updateById(plan);
        return Result.success("套餐已更新", plan);
    }

    /** 请求体：邀请码 */
    @lombok.Data
    public static class AcceptRequest {
        private String code;
    }
}
