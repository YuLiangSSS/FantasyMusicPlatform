package com.fantasy.library.controller;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.model.NotificationInternalRequest;
import com.fantasy.common.result.Result;
import com.fantasy.library.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 消息通知中心「跨服务内部接口」
 * <p>仅供 user-service 申诉模块等内部服务调用，通过 X-Internal-Key 校验，
 * 网关会剥离客户端伪造的同名头，外部不可访问。</p>
 */
@RestController
@RequestMapping("/api/library/notifications/internal")
@RequiredArgsConstructor
public class NotificationInternalController {

    private final NotificationService notificationService;

    @Value("${fantasy.internal.key}")
    private String internalKey;

    /** 批量写入通知（申诉提交 → 管理员待办；申诉处理 → 用户结果通知） */
    @PostMapping("/batch")
    public Result<Void> createBatch(@RequestHeader(CommonConstants.HEADER_INTERNAL_KEY) String key,
                                    @RequestBody NotificationInternalRequest request) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        notificationService.internalCreateBatch(request);
        return Result.success("ok", null);
    }

    /** 按 type + bizId 标记已读（申诉处理完成时清掉对应管理员待办） */
    @PostMapping("/read-by-biz")
    public Result<Void> readByBiz(@RequestHeader(CommonConstants.HEADER_INTERNAL_KEY) String key,
                                  @RequestBody Map<String, Object> body) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        String type = body.get("type") == null ? null : String.valueOf(body.get("type"));
        Long bizId = body.get("bizId") instanceof Number n ? n.longValue()
                : (body.get("bizId") instanceof String t && StringUtils.hasText(t) ? Long.parseLong(t) : null);
        notificationService.markReadByBiz(type, bizId);
        return Result.success("ok", null);
    }
}
