package com.fantasy.library.client;

import com.fantasy.common.model.UserVO;
import com.fantasy.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * 通过 OpenFeign + Nacos 负载均衡调用用户服务（消息通知富化发送人信息、公告全量投放）
 */
@FeignClient(name = "fantasy-user-service", path = "/api/user")
public interface UserClient {

    /** 批量获取用户公开信息（消息卡片补全昵称 / 头像） */
    @PostMapping("/profile/batch")
    Result<List<UserVO>> profilesBatch(@RequestBody List<Long> ids);

    /** 管理员专用：全量用户ID列表（公告投放目标） */
    @GetMapping("/admin/user-ids")
    Result<List<Long>> adminUserIds();
}
