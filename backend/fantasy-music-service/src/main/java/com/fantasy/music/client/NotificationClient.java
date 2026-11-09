package com.fantasy.music.client;

import com.fantasy.common.model.NotificationInternalRequest;
import com.fantasy.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 调用 library-service 的消息通知内部接口（X-Internal-Key 由 InternalKeyInterceptor 附加）。
 *
 * <p>用于把审核结果推送给音乐人：AI 自动驳回时通知违规原因，便于创作者修改后重新提交。</p>
 */
@FeignClient(name = "fantasy-library-service", contextId = "libraryNotificationClient",
        path = "/api/library/notifications/internal")
public interface NotificationClient {

    @PostMapping("/batch")
    Result<Void> createBatch(@RequestBody NotificationInternalRequest request);
}
