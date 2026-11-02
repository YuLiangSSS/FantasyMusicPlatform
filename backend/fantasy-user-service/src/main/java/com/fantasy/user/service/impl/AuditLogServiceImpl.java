package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.entity.AuditLog;
import com.fantasy.user.mapper.AuditLogMapper;
import com.fantasy.user.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 审计日志服务：写入失败只记 warn 日志，不影响业务主流程；IP 从当前请求尽力解析。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogServiceImpl implements AuditLogService {

    private final AuditLogMapper auditLogMapper;

    @Override
    public void record(String action, String targetType, Long targetId, String detail) {
        recordBy(UserContext.getUserId(), UserContext.getUsername(), action, targetType, targetId, detail);
    }

    @Override
    public void recordBy(Long operatorId, String operatorName, String action, String targetType, Long targetId,
                         String detail) {
        try {
            AuditLog auditLog = new AuditLog();
            auditLog.setOperatorId(operatorId);
            auditLog.setOperatorName(operatorName);
            auditLog.setAction(action);
            auditLog.setTargetType(targetType);
            auditLog.setTargetId(targetId);
            auditLog.setDetail(detail);
            auditLog.setIp(currentIp());
            auditLogMapper.insert(auditLog);
        } catch (Exception e) {
            log.warn("[审计日志] 记录失败 action={} target={}:{}", action, targetType, targetId, e);
        }
    }

    @Override
    public PageResult<AuditLog> page(int page, int size, String action) {
        LambdaQueryWrapper<AuditLog> wrapper = new LambdaQueryWrapper<AuditLog>()
                .eq(StringUtils.hasText(action), AuditLog::getAction, action)
                .orderByDesc(AuditLog::getId);
        Page<AuditLog> result = auditLogMapper.selectPage(
                new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100)), wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), result.getCurrent(), result.getSize());
    }

    /** 从当前请求解析客户端 IP（网关会带 X-Forwarded-For），拿不到就留空 */
    private static String currentIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String forwarded = attrs.getRequest().getHeader("X-Forwarded-For");
            if (StringUtils.hasText(forwarded)) {
                return forwarded.split(",")[0].trim();
            }
            return attrs.getRequest().getRemoteAddr();
        }
        return null;
    }
}
