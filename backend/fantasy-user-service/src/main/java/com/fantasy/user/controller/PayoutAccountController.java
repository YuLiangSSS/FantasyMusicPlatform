package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.dto.PayoutAccountRequest;
import com.fantasy.user.dto.PayoutAccountVO;
import com.fantasy.user.service.PayoutAccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 第三方收款账户绑定（SVC-01）：星币提现的打款账户管理
 */
@RestController
@RequestMapping("/api/user/payout-accounts")
@RequiredArgsConstructor
public class PayoutAccountController {

    private final PayoutAccountService payoutAccountService;

    /** 我的收款账户列表（账号脱敏展示，默认账户排最前） */
    @GetMapping
    public Result<List<PayoutAccountVO>> list() {
        return Result.success(payoutAccountService.list(UserContext.requireUserId()));
    }

    /** 绑定收款账户（最多 5 个，首个自动设为默认） */
    @PostMapping
    public Result<Void> bind(@Valid @RequestBody PayoutAccountRequest request) {
        payoutAccountService.bind(UserContext.requireUserId(), request);
        return Result.success("绑定成功", null);
    }

    /** 解绑收款账户 */
    @DeleteMapping("/{id}")
    public Result<Void> remove(@PathVariable Long id) {
        payoutAccountService.remove(UserContext.requireUserId(), id);
        return Result.success("已解绑", null);
    }
}
