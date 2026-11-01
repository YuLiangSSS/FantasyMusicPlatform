package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.dto.VipOrderCreateRequest;
import com.fantasy.user.dto.VipOrderVO;
import com.fantasy.user.dto.VipPayResultVO;
import com.fantasy.user.dto.VipPlanVO;
import com.fantasy.user.dto.VipRenewTestRequest;
import com.fantasy.user.dto.VipStatusVO;
import com.fantasy.user.service.VipService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * VIP 会员与模拟支付接口（全部需登录，由网关统一鉴权）
 */
@RestController
@RequestMapping("/api/user/vip")
@RequiredArgsConstructor
public class VipController {

    private final VipService vipService;

    /** 会员套餐列表 */
    @GetMapping("/plans")
    public Result<List<VipPlanVO>> plans() {
        return Result.success(vipService.listPlans());
    }

    /** 当前用户 VIP 状态 */
    @GetMapping("/status")
    public Result<VipStatusVO> status() {
        return Result.success(vipService.status(UserContext.requireUserId()));
    }

    /** 创建 VIP 订单（状态 PENDING） */
    @PostMapping("/orders")
    public Result<VipOrderVO> createOrder(@Valid @RequestBody VipOrderCreateRequest request) {
        return Result.success("订单创建成功", vipService.createOrder(UserContext.requireUserId(), request));
    }

    /**
     * 发起支付。
     *
     * <p>{@code method} 可选 MOCK（默认，演示用）/ ALIPAY（支付宝沙箱，返回 payUrl）/
     * WXPAY（微信支付，需要商户号，未配置会返回 4007）。</p>
     */
    @PostMapping("/orders/{id}/pay")
    public Result<VipPayResultVO> payOrder(@PathVariable Long id,
                                           @RequestParam(required = false) String method) {
        VipPayResultVO result = vipService.payOrder(UserContext.requireUserId(), id, method);
        if (result.getPayUrl() != null) {
            return Result.success("请在支付页面完成付款", result);
        }
        return Result.success("支付成功", result);
    }

    /** 取消未支付订单 */
    @PostMapping("/orders/{id}/cancel")
    public Result<VipOrderVO> cancelOrder(@PathVariable Long id) {
        return Result.success("订单已取消", vipService.cancelOrder(UserContext.requireUserId(), id));
    }

    /** 最近 VIP 订单（按创建时间倒序，最多 20 条） */
    @GetMapping("/orders")
    public Result<List<VipOrderVO>> orders(@RequestParam(defaultValue = "5") Integer limit) {
        return Result.success(vipService.recentOrders(UserContext.requireUserId(), limit));
    }

    /** 内测模拟续费（仅 TESTER，免费增加天数） */
    @PostMapping("/test/renew")
    public Result<VipStatusVO> testRenew(@Valid @RequestBody VipRenewTestRequest request) {
        return Result.success("VIP 续费成功",
                vipService.testerRenew(UserContext.requireUserId(), request.getDays()));
    }

    /** 内测模拟过期（仅 TESTER） */
    @PostMapping("/test/expire")
    public Result<VipStatusVO> testExpire() {
        return Result.success("已模拟 VIP 过期",
                vipService.testerExpire(UserContext.requireUserId()));
    }
}
