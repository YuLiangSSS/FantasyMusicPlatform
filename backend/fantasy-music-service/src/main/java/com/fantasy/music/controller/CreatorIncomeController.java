package com.fantasy.music.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.WithdrawApplyRequest;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.entity.SingerIncome;
import com.fantasy.music.entity.WithdrawApply;
import com.fantasy.music.service.CreatorService;
import com.fantasy.music.service.IncomeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 创作者中心「收益与提现」（SRS SET-02 / SET-03）。
 *
 * <p>与其它创作者接口一样，歌手身份由登录用户推导，不接受前端传 singerId。</p>
 */
@RestController
@RequestMapping("/api/music/creator")
@RequiredArgsConstructor
public class CreatorIncomeController {

    private final CreatorService creatorService;
    private final IncomeService incomeService;

    /** 收益汇总：{ total, pending, settled, withdrawn, withdrawable, tiers } */
    @GetMapping("/income/summary")
    public Result<Map<String, Object>> summary() {
        return Result.success(incomeService.summary(requireSinger()));
    }

    /** 收益账单（可按账期 yyyy-MM 过滤） */
    @GetMapping("/income")
    public Result<PageResult<SingerIncome>> income(@RequestParam(required = false) String month,
                                                   @RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "10") int size) {
        return Result.success(incomeService.list(requireSinger(), month, page, size));
    }

    /** 申请提现（三档：1000 / 5000 / 10000 星币） */
    @PostMapping("/withdraw")
    public Result<WithdrawApply> withdraw(@Valid @RequestBody WithdrawApplyRequest request) {
        Long userId = UserContext.requireUserId();
        return Result.success("提现申请已提交，等待平台打款",
                incomeService.applyWithdraw(requireSinger(), userId, request.getCoins(),
                        request.getChannel(), request.getAccount()));
    }

    /** 我的提现记录 */
    @GetMapping("/withdrawals")
    public Result<PageResult<WithdrawApply>> withdrawals(@RequestParam(defaultValue = "1") int page,
                                                         @RequestParam(defaultValue = "10") int size) {
        return Result.success(incomeService.myWithdrawals(requireSinger(), page, size));
    }

    private SingerInfo requireSinger() {
        SingerInfo singer = creatorService.mySinger(UserContext.requireUserId());
        if (singer == null) {
            throw new BizException("你还没有开通音乐人身份，请先完成认证");
        }
        return singer;
    }
}
