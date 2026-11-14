package com.fantasy.music.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 提现申请（歌手，SRS SET-02） */
@Data
public class WithdrawApplyRequest {

    /** 只能取 1000 / 5000 / 10000 */
    @NotNull(message = "请选择提现档位")
    private Long coins;

    /** ALIPAY / WXPAY / BANK */
    @Size(max = 16, message = "渠道过长")
    private String channel;

    /** 收款账户 ID（来自个人中心已绑定账户；为空时使用默认账户） */
    private Long accountId;

    /** 收款账户（可空，默认取账号绑定信息） */
    @Size(max = 120, message = "收款账户过长")
    private String account;
}
