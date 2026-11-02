package com.fantasy.user.controller;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.result.Result;
import com.fantasy.user.dto.VipStatusVO;
import com.fantasy.user.service.UserSettingsService;
import com.fantasy.user.service.VipService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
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
    private final UserSettingsService userSettingsService;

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

    /** 按通知偏好过滤用户ID（SVC-11 消息发送前查偏好）：body { userIds: [], pref } */
    @PostMapping("/settings/internal/allowed")
    public Result<List<Long>> allowedByPref(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestBody Map<String, Object> body) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        List<Long> userIds = new ArrayList<>();
        Object raw = body == null ? null : body.get("userIds");
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Number n) {
                    userIds.add(n.longValue());
                } else if (item != null && StringUtils.hasText(String.valueOf(item))) {
                    try {
                        userIds.add(Long.parseLong(String.valueOf(item).trim()));
                    } catch (NumberFormatException ignored) {
                        // 跳过非法 ID
                    }
                }
            }
        }
        String pref = body == null || body.get("pref") == null ? null : String.valueOf(body.get("pref"));
        return Result.success(userSettingsService.filterAllowedByPref(userIds, pref));
    }
}
