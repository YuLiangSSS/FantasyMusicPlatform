package com.fantasy.user.client;

import com.fantasy.common.model.NotificationInternalRequest;
import com.fantasy.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * 调用消息通知中心「跨服务内部接口」（fantasy-library-service）
 * <p>由 InternalKeyInterceptor 自动附加 X-Internal-Key，无需业务侧处理。</p>
 */
@FeignClient(name = "fantasy-library-service", path = "/api/library/notifications/internal")
public interface NotificationInternalClient {

    /** 批量写入通知（申诉提交 → 管理员待办；申诉处理 → 用户结果通知） */
    @PostMapping("/batch")
    Result<Void> createBatch(@RequestBody NotificationInternalRequest request);

    /** 按 type + bizId 标记已读（申诉处理完成时清掉对应管理员待办） */
    @PostMapping("/read-by-biz")
    Result<Void> readByBiz(@RequestBody Map<String, Object> body);
}
