package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.user.dto.LoginRequest;
import com.fantasy.user.dto.LoginResponse;
import com.fantasy.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 独立后台登录接口（SRS ACC-02）。
 *
 * <p>与前台 {@code /api/auth/login} 隔离：只接受管理员账号，签发 8 小时后台令牌，
 * 登录成功写审计日志。前端使用独立的后台登录页（/admin/login），登录后进入后台看板。</p>
 */
@RestController
@RequestMapping("/api/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {

    private final UserService userService;

    @PostMapping("/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return Result.success("登录成功", userService.adminLogin(request));
    }
}
