package com.fantasy.library.client;

import com.fantasy.common.model.UserVO;
import com.fantasy.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

/**
 * 通过 OpenFeign + Nacos 负载均衡调用用户服务（消息通知富化发送人信息、公告全量投放）
 */
@FeignClient(name = "fantasy-user-service", path = "/api/user")
public interface UserClient {

    /** 批量获取用户公开信息（消息卡片补全昵称 / 头像） */
    @PostMapping("/profile/batch")
    Result<List<UserVO>> profilesBatch(@RequestBody List<Long> ids);

    /** 内部接口：冻结用户（举报处置联动，SRS ADM-06）：days=0 永久 */
    @PostMapping("/admin/internal/ban")
    Result<Void> internalBan(@RequestParam("userId") Long userId,
                             @RequestParam("days") int days,
                             @RequestParam("reason") String reason);

    /** 内部接口：全量用户ID列表（公告投放目标，X-Internal-Key 校验） */
    @GetMapping("/admin/internal/user-ids")
    Result<List<Long>> adminUserIds();

    /** 内部接口：按角色取用户ID（ADM-04 定向推送：USER/ARTIST） */
    @GetMapping("/admin/internal/user-ids")
    Result<List<Long>> userIdsByRole(@RequestParam("role") String role);

    /** 查询用户 VIP 权益状态（下载有效期等权益判定用）：{ vip: true/false, vipType } */
    @GetMapping("/vip/internal/status")
    Result<Map<String, Object>> vipStatus(@RequestParam("userId") Long userId);

    /** 审计日志（内部接口）：记录本服务的后台管理动作（如公告发布），操作人显式传入 */
    @PostMapping("/audit/internal")
    Result<Void> recordAudit(@RequestBody Map<String, Object> body);

    /** 按通知偏好过滤用户ID（SVC-11 消息发送前查偏好）：body { userIds: [], pref } */
    @PostMapping("/settings/internal/allowed")
    Result<List<Long>> settingsAllowed(@RequestBody Map<String, Object> body);
}
