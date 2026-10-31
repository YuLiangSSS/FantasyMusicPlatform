package com.fantasy.user.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 模拟支付结果
 */
@Data
public class VipPayResultVO implements Serializable {

    private Long orderId;

    private String orderNo;

    /** PAID */
    private String status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime payTime;

    /** 支付后的最新 VIP 状态 */
    private VipStatusVO vip;

    /** 本次使用的支付方式：MOCK / ALIPAY / WXPAY */
    private String payMethod;

    /** 支付宝跳转地址；MOCK 或未就绪时为空，前端据此决定是否打开新窗口 */
    private String payUrl;

    /**
     * 二维码内容：优先是当面付返回的 qr_code（支付宝 App 直接扫），
     * 拿不到（沙箱未签约当面付）时退化为收银台链接，前端照样画成二维码。
     */
    private String qrCode;

    /** 二维码类型：NATIVE（支付宝官方付款码，可直接扫）/ PAGE_URL（降级：只是收银台网页链接） */
    private String qrMode;
}
