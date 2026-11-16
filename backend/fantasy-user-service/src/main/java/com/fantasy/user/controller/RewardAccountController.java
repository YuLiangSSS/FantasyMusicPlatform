package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.entity.RewardTx;
import com.fantasy.user.service.RewardAccountService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 签到收益账户（SRS 2.12）：与星币钱包分开记账，签到奖励进这里、也只能从这里提现。
 */
@RestController
@RequestMapping("/api/user/reward-account")
@RequiredArgsConstructor
public class RewardAccountController {

    private final RewardAccountService rewardAccountService;

    /** 收益账户总览：签到收益余额 / 累计获得 / 星币钱包余额（只读对照）/ 最近流水 */
    @GetMapping
    public Result<Map<String, Object>> overview() {
        return Result.success(rewardAccountService.overview(UserContext.requireUserId()));
    }

    /** 签到收益流水 */
    @GetMapping("/transactions")
    public Result<List<RewardTx>> transactions(@RequestParam(defaultValue = "10") Integer limit) {
        return Result.success(rewardAccountService.transactions(UserContext.requireUserId(), limit));
    }
}
