package com.fantasy.user.client;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.NotificationInternalRequest;
import com.fantasy.common.result.Result;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 消息通知中心内部接口调用封装：异常降级，申诉主流程不因通知失败而中断
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationInternalGateway {

    private final NotificationInternalClient client;

    /** 批量写入通知（失败只记日志，不阻断申诉提交） */
    public void createBatch(NotificationInternalRequest request) {
        try {
            Result<Void> result = client.createBatch(request);
            if (result == null || !result.isOk()) {
                log.warn("[Feign] 内部通知批量写入返回非成功 code={}", result == null ? null : result.getCode());
            }
        } catch (FeignException e) {
            log.error("[Feign] 内部通知批量写入失败 status={} type={}", e.status(),
                    request == null ? null : request.getType());
        } catch (Exception e) {
            log.error("[Feign] 内部通知批量写入异常 type={}", request == null ? null : request.getType(), e);
        }
    }

    /** 按 type + bizId 标记已读 */
    public void readByBiz(String type, Long bizId) {
        try {
            client.readByBiz(Map.of("type", type == null ? "" : type, "bizId", bizId == null ? "" : bizId));
        } catch (Exception e) {
            log.warn("[Feign] 内部通知按 biz 标记已读失败 type={} bizId={}：{}", type, bizId, e.getMessage());
        }
    }

    /** 调用方期望抛业务异常时使用（保留语义，暂未启用） */
    public void createBatchStrict(NotificationInternalRequest request) {
        try {
            Result<Void> result = client.createBatch(request);
            if (result == null || !result.isOk()) {
                throw new BizException(result == null ? "通知服务异常" : result.getMessage());
            }
        } catch (FeignException e) {
            throw new BizException("通知服务暂时不可用，请稍后再试");
        }
    }
}
