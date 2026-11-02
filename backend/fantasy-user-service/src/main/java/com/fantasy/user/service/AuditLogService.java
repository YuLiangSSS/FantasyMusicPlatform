package com.fantasy.user.service;

import com.fantasy.common.result.PageResult;
import com.fantasy.user.entity.AuditLog;

/**
 * 后台操作审计日志（SVC-01）：记录失败只打日志，绝不影响主流程。
 */
public interface AuditLogService {

    /** 记录一条审计日志（当前登录的管理员为操作人） */
    void record(String action, String targetType, Long targetId, String detail);

    /** 跨服务调用：操作人由调用方显式传入（Feign 身份头不带签名，下游不信任） */
    void recordBy(Long operatorId, String operatorName, String action, String targetType, Long targetId,
                  String detail);

    /** 管理员分页查询审计日志（按时间倒序） */
    PageResult<AuditLog> page(int page, int size, String action);
}
