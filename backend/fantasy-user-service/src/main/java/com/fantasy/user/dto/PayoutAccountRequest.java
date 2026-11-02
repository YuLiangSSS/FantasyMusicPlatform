package com.fantasy.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 绑定第三方收款账户请求
 */
@Data
public class PayoutAccountRequest {

    /** 收款渠道：ALIPAY / WECHAT / BANK（银行卡为演示用途，不做真实校验） */
    @NotBlank(message = "请选择收款渠道")
    @Pattern(regexp = "ALIPAY|WECHAT|BANK", message = "收款渠道不合法")
    private String channel;

    /** 开户行（仅银行卡渠道填写，演示用途） */
    @Size(max = 64, message = "开户行信息过长")
    private String bankName;

    /** 收款人真实姓名 */
    @NotBlank(message = "请填写收款人姓名")
    @Size(max = 32, message = "姓名过长")
    private String accountName;

    /** 收款账号 */
    @NotBlank(message = "请填写收款账号")
    @Size(max = 64, message = "账号过长")
    private String accountNo;
}
