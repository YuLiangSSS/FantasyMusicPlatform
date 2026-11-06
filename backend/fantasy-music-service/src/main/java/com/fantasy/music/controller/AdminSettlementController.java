package com.fantasy.music.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.WithdrawHandleRequest;
import com.fantasy.music.entity.WithdrawApply;
import com.fantasy.music.service.IncomeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 后台收益结算与提现审核（SRS SET-02 / SET-03，管理员）。
 *
 * <p>结算：把某个账期（yyyy-MM）的待结算收益置为已结算，之后歌手才可提现；
 * 提现审核：打款完成（PAY）或驳回（REJECT）。</p>
 */
@RestController
@RequestMapping("/api/music/admin")
@RequiredArgsConstructor
public class AdminSettlementController {

    private final IncomeService incomeService;

    /** 执行月度结算：{ month?, } → { batch, month, count, coins } */
    @PostMapping("/settlement/run")
    public Result<Map<String, Object>> runSettlement(@RequestParam(required = false) String month) {
        requireAdmin();
        return Result.success("结算完成", incomeService.settleMonth(month));
    }

    /** 提现申请列表（status 为空查全部） */
    @GetMapping("/withdrawals")
    public Result<PageResult<WithdrawApply>> withdrawals(@RequestParam(required = false) String status,
                                                         @RequestParam(defaultValue = "1") int page,
                                                         @RequestParam(defaultValue = "10") int size) {
        requireAdmin();
        return Result.success(incomeService.adminWithdrawals(status, page, size));
    }

    /** 处理提现：{ action: PAY | REJECT, note } */
    @PostMapping("/withdrawals/{id}/handle")
    public Result<WithdrawApply> handle(@PathVariable Long id, @Valid @RequestBody WithdrawHandleRequest request) {
        requireAdmin();
        return Result.success("提现已处理",
                incomeService.handle(UserContext.requireUserId(), id, request.getAction(), request.getNote()));
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
