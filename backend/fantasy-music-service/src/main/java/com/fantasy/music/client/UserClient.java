package com.fantasy.music.client;

import com.fantasy.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

/**
 * 通过 OpenFeign + Nacos 负载均衡调用用户服务（播放权益判定、歌手身份升级）
 * <p>由 InternalKeyInterceptor 自动附加 X-Internal-Key，无需业务侧处理。</p>
 */
@FeignClient(name = "fantasy-user-service", path = "/api/user")
public interface UserClient {

    /** 查询用户 VIP 权益状态：{ vip: true/false, vipType } */
    @GetMapping("/vip/internal/status")
    Result<Map<String, Object>> vipStatus(@RequestParam("userId") Long userId);

    /** 把用户升级为歌手（ARTIST）身份：歌手本质是用户，多一个音乐人身份（幂等） */
    @PostMapping("/artist/internal/upgrade")
    Result<Map<String, Object>> upgradeToArtist(@RequestParam("userId") Long userId);

    /** 内部扣星币（购买收费单曲 / 打赏 / 推广预算）：成功返回 { paid: true, balance } */
    @PostMapping("/wallet/internal/spend")
    Result<Map<String, Object>> spend(@RequestBody Map<String, Object> body);

    /** 内部入账（推广委托驳回退款）：返回 { earned: true, balance } */
    @PostMapping("/wallet/internal/earn")
    Result<Map<String, Object>> earn(@RequestBody Map<String, Object> body);

    /** 内部查询默认/指定收款账户（提现校验）：无绑定返回 null */
    @GetMapping("/admin/internal/payout-account")
    Result<Map<String, Object>> payoutAccount(@RequestParam("userId") Long userId,
                                              @RequestParam(value = "accountId", required = false) Long accountId);
}
