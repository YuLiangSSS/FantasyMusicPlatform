package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.dto.RealNameRequest;
import com.fantasy.user.dto.RealNameVO;
import com.fantasy.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 实名认证（SRS ACC-05）：绑定收款账户前需先完成实名，收款人姓名须与实名一致。
 */
@RestController
@RequestMapping("/api/user/real-name")
@RequiredArgsConstructor
public class RealNameController {

    private final UserService userService;

    @GetMapping
    public Result<RealNameVO> status() {
        return Result.success(userService.getRealName(UserContext.requireUserId()));
    }

    @PostMapping
    public Result<RealNameVO> submit(@Valid @RequestBody RealNameRequest request) {
        return Result.success("实名认证成功", userService.submitRealName(UserContext.requireUserId(), request));
    }
}
