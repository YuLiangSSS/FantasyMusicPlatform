package com.fantasy.user.controller;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.result.Result;
import com.fantasy.user.service.AuditLogService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计日志「跨服务内部接口」：library-service 等服务记录各自后台管理动作（如公告发布）。
 * <p>通过 X-Internal-Key 校验，网关会剥离客户端伪造的同名头，外部不可访问；
 * 操作人信息由调用方在自己的 UserContext 中取好后显式传入（Feign 身份头不带签名，下游不信任）。</p>
 */
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class AuditInternalController {

    private final AuditLogService auditLogService;

    @Value("${fantasy.internal.key}")
    private String internalKey;

    @PostMapping("/audit/internal")
    public Result<Void> record(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestBody AuditInternalRequest request) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        if (request == null || !StringUtils.hasText(request.getAction())) {
            return Result.error(400, "审计动作不能为空");
        }
        auditLogService.recordBy(request.getOperatorId(), request.getOperatorName(),
                request.getAction(), request.getTargetType(), request.getTargetId(), request.getDetail());
        return Result.success("ok", null);
    }

    @Data
    public static class AuditInternalRequest {
        private Long operatorId;
        private String operatorName;
        private String action;
        private String targetType;
        private Long targetId;
        private String detail;
    }
}
