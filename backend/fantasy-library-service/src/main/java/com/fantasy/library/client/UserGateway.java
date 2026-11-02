package com.fantasy.library.client;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.UserVO;
import com.fantasy.common.result.Result;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 用户服务调用封装：统一处理 Feign 异常与业务错误码
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserGateway {

    private final UserClient userClient;

    /**
     * 批量获取用户公开信息（尽力而为：失败降级为空列表，消息卡片回退展示「幻乐用户」）
     */
    public List<UserVO> profiles(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        try {
            Result<List<UserVO>> result = userClient.profilesBatch(ids);
            if (result == null || !result.isOk() || result.getData() == null) {
                return List.of();
            }
            return result.getData();
        } catch (FeignException e) {
            log.warn("[Feign] 批量获取用户信息失败 size={} status={}", ids.size(), e.status());
            return List.of();
        }
    }

    /**
     * 全量用户ID列表（管理员发布公告时使用；调用方需持有管理员身份，用户服务侧校验）
     */
    public List<Long> allUserIds() {
        try {
            Result<List<Long>> result = userClient.adminUserIds();
            if (result == null || !result.isOk() || result.getData() == null) {
                throw new BizException("用户服务返回异常");
            }
            return result.getData();
        } catch (FeignException e) {
            log.error("[Feign] 获取全量用户ID失败 status={}", e.status());
            throw new BizException("用户服务暂时不可用，请稍后再试");
        }
    }

    /**
     * 审计留痕（尽力而为：失败只记 warn，绝不影响公告发布等主流程）
     */
    public void recordAudit(String action, String targetType, Long targetId, String detail) {
        try {
            Map<String, Object> body = new java.util.HashMap<>();
            body.put("operatorId", com.fantasy.common.security.UserContext.getUserId());
            body.put("operatorName", com.fantasy.common.security.UserContext.getUsername());
            body.put("action", action);
            body.put("targetType", targetType);
            body.put("targetId", targetId);
            body.put("detail", detail);
            userClient.recordAudit(body);
        } catch (Exception e) {
            log.warn("[Feign] 审计日志写入失败 action={}", action, e);
        }
    }

    /** id -> UserVO 映射（用于消息卡片富化） */
    public Map<Long, UserVO> profileMap(List<Long> ids) {
        return profiles(ids).stream()
                .filter(user -> user != null && user.getId() != null)
                .collect(Collectors.toMap(UserVO::getId, Function.identity(), (a, b) -> a));
    }
}
