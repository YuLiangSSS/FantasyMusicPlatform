package com.fantasy.user.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 收款账户视图（账号脱敏展示）
 */
@Data
public class PayoutAccountVO {

    private Long id;

    /** 收款渠道：ALIPAY / WECHAT / BANK */
    private String channel;

    /** 开户行（仅银行卡渠道有值） */
    private String bankName;

    /** 收款人姓名 */
    private String accountName;

    /** 脱敏后的收款账号，如 138****0000 / ab***@fm.com */
    private String maskedAccountNo;

    /** 是否默认打款账户 */
    private Boolean isDefault;

    private LocalDateTime createTime;
}
