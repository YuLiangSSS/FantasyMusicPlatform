package com.fantasy.user.controller;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.result.Result;
import com.fantasy.user.dto.VipStatusVO;
import com.fantasy.user.service.VipService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 用户服务「跨服务内部接口」
 * <p>仅供 music-service 等内部服务调用，通过 X-Internal-Key 校验，
 * 网关会剥离客户端伪造的同名头，外部不可访问。</p>
 */
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserInternalController {

    private final VipService vipService;

    @Value("${fantasy.internal.key}")
    private String internalKey;

    /** 查询用户 VIP 权益状态（播放权益判定用）：{ vip: true/false, vipType } */
    @GetMapping("/vip/internal/status")
    public Result<Map<String, Object>> vipStatus(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestParam Long userId) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        VipStatusVO status = vipService.status(userId);
        return Result.success(Map.of(
                "vip", Boolean.TRUE.equals(status.getActive()),
                "vipType", status.getVipType() == null ? "NORMAL" : status.getVipType()));
    }
}
