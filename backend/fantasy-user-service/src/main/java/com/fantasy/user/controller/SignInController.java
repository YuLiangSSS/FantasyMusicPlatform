package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.service.SignInService;
import com.fantasy.user.util.RequestIp;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 每日签到与星币奖励（SRS 2.12 UC-MSG-02 / SVC-11）
 */
@RestController
@RequestMapping("/api/user/signin")
@RequiredArgsConstructor
public class SignInController {

    private final SignInService signInService;

    /** 签到状态 + 本月签到日历：{ signedToday, rewardCoins, continuousDays, signCalendar, ... } */
    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success(signInService.status(UserContext.requireUserId()));
    }

    /** 今日签到：基础奖励 + 连续签到达标奖励直接入钱包 */
    @PostMapping
    public Result<Map<String, Object>> signIn(HttpServletRequest request) {
        String ip = RequestIp.resolve(request);
        return Result.success("签到成功", signInService.signIn(UserContext.requireUserId(), ip));
    }

    /** 月度签到记录：不传 year/month 时返回当前月 */
    @GetMapping("/records")
    public Result<Map<String, Object>> records(@RequestParam(required = false) Integer year,
                                               @RequestParam(required = false) Integer month) {
        return Result.success(signInService.records(UserContext.requireUserId(), year, month));
    }
}
