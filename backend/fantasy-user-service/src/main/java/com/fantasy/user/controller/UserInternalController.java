package com.fantasy.user.controller;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.result.Result;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.user.dto.BanRequest;
import com.fantasy.user.dto.VipStatusVO;
import com.fantasy.user.entity.User;
import com.fantasy.user.entity.UserThirdAccount;
import com.fantasy.user.mapper.UserMapper;
import com.fantasy.user.mapper.UserThirdAccountMapper;
import com.fantasy.user.service.AppealService;
import com.fantasy.user.service.UserSettingsService;
import com.fantasy.user.service.WalletService;
import com.fantasy.user.service.VipService;
import com.fantasy.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 用户服务「跨服务内部接口」
 * <p>仅供 music-service 等内部服务调用，通过 X-Internal-Key 校验，
 * 网关会剥离客户端伪造的同名头，外部不可访问。</p>
 */
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserInternalController {

    private final VipService vipService;
    private final UserSettingsService userSettingsService;
    private final UserMapper userMapper;
    private final UserThirdAccountMapper thirdAccountMapper;
    private final WalletService walletService;
    private final UserService userService;
    private final AppealService appealService;

    @Value("${fantasy.internal.key}")
    private String internalKey;

    /** 查询用户 VIP 权益状态（播放权益判定用）：{ vip: true/false, vipType } */
    @GetMapping("/vip/internal/status")
    public Result<Map<String, Object>> vipStatus(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestParam Long userId) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        VipStatusVO status = vipService.status(userId);
        // 过期后等级必须归零，否则曲库/下载会把已过期 SVIP 继续当会员
        boolean active = Boolean.TRUE.equals(status.getActive());
        int effectiveLevel = active && status.getLevel() != null ? status.getLevel() : 0;
        // 供曲库/下载计算离线有效期时封顶，避免会员到期后离线文件还能听
        java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("vip", active);
        data.put("vipType", status.getVipType() == null ? "NORMAL" : status.getVipType());
        data.put("vipLevel", effectiveLevel);
        data.put("vipExpireTime", status.getVipExpireTime() == null ? null
                : status.getVipExpireTime().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        return Result.success(data);
    }

    /** 全量用户ID列表（内部接口：公告全量投放使用，不依赖网关注入的管理员身份） */
    @GetMapping("/admin/internal/user-ids")
    public Result<List<Long>> allUserIds(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestParam(required = false) String role) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        if (!StringUtils.hasText(role)) {
            return Result.success(userService.allUserIds());
        }
        List<Long> ids = userMapper.selectList(new LambdaQueryWrapper<User>()
                        .eq(User::getRole, role.trim().toUpperCase()))
                .stream().map(User::getId).toList();
        return Result.success(ids);
    }

    /** 内部冻结用户（举报处置联动，SRS ADM-06）：days=0 表示永久，缺省 7 天 */
    @PostMapping("/admin/internal/ban")
    public Result<Void> internalBan(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestParam Long userId,
            @RequestParam(defaultValue = "7") int days,
            @RequestParam(required = false) String reason) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        BanRequest request = new BanRequest();
        request.setUserId(userId);
        request.setDays(days);
        request.setReason(StringUtils.hasText(reason) ? reason : "举报处置：违规内容");
        appealService.ban(userId, request);
        return Result.success("用户已冻结", null);
    }

    /** 内部查询默认/指定收款账户（提现校验，SRS SET-02）：无绑定返回 null */
    @GetMapping("/admin/internal/payout-account")
    public Result<Map<String, Object>> payoutAccount(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestParam Long userId,
            @RequestParam(required = false) Long accountId) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        UserThirdAccount account;
        if (accountId != null) {
            account = thirdAccountMapper.selectById(accountId);
            if (account == null || !userId.equals(account.getUserId())) {
                return Result.error(404, "收款账户不存在");
            }
        } else {
            account = thirdAccountMapper.selectOne(new LambdaQueryWrapper<UserThirdAccount>()
                    .eq(UserThirdAccount::getUserId, userId)
                    .orderByDesc(UserThirdAccount::getIsDefault)
                    .orderByAsc(UserThirdAccount::getId)
                    .last("limit 1"));
        }
        if (account == null) {
            return Result.success(null);
        }
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("id", account.getId());
        data.put("channel", account.getChannel());
        data.put("accountName", account.getAccountName());
        data.put("accountNo", account.getAccountNo());
        data.put("bankName", account.getBankName());
        return Result.success(data);
    }

    /** 按通知偏好过滤用户ID（SVC-11 消息发送前查偏好）：body { userIds: [], pref } */
    @PostMapping("/settings/internal/allowed")
    public Result<List<Long>> allowedByPref(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestBody Map<String, Object> body) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        List<Long> userIds = new ArrayList<>();
        Object raw = body == null ? null : body.get("userIds");
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Number n) {
                    userIds.add(n.longValue());
                } else if (item != null && StringUtils.hasText(String.valueOf(item))) {
                    try {
                        userIds.add(Long.parseLong(String.valueOf(item).trim()));
                    } catch (NumberFormatException ignored) {
                        // 跳过非法 ID
                    }
                }
            }
        }
        String pref = body == null || body.get("pref") == null ? null : String.valueOf(body.get("pref"));
        return Result.success(userSettingsService.filterAllowedByPref(userIds, pref));
    }

    /**
     * 升级为歌手（音乐人）身份：歌手本质是用户，开通创作者中心时由 music-service 内部调用。
     * <p>幂等：已经是 ARTIST 直接返回成功；ADMIN 保持不变（管理员本身权限更大）。</p>
     */
    @PostMapping("/artist/internal/upgrade")
    public Result<Map<String, Object>> upgradeToArtist(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestParam Long userId) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            return Result.error(404, "用户不存在");
        }
        if (CommonConstants.ROLE_ADMIN.equals(user.getRole())) {
            return Result.success(Map.of("role", CommonConstants.ROLE_ADMIN, "changed", false));
        }
        boolean changed = !CommonConstants.ROLE_ARTIST.equals(user.getRole());
        if (changed) {
            User update = new User();
            update.setId(userId);
            update.setRole(CommonConstants.ROLE_ARTIST);
            userMapper.updateById(update);
        }
        return Result.success(Map.of("role", CommonConstants.ROLE_ARTIST, "changed", changed));
    }

    /**
     * 内部扣星币（曲库服务购买收费单曲时调用）：成功返回 { paid: true, balance }。
     * <p>钱包是唯一写入口仍在 user-service，这里只暴露给内部服务（X-Internal-Key 校验）。</p>
     */
    @PostMapping("/wallet/internal/spend")
    public Result<Map<String, Object>> spend(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestBody Map<String, Object> body) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        Long userId = asLong(body == null ? null : body.get("userId"));
        Long coins = asLong(body == null ? null : body.get("coins"));
        if (userId == null || coins == null || coins <= 0) {
            return Result.error(400, "扣费参数不合法");
        }
        String bizNo = body.get("bizNo") == null ? null : String.valueOf(body.get("bizNo"));
        String remark = body.get("remark") == null ? "内部扣费" : String.valueOf(body.get("remark"));
        if (!walletService.spend(userId, coins, bizNo, remark)) {
            return Result.error(1006, "星币余额不足，请先充值");
        }
        return Result.success(Map.of("paid", true, "balance", walletService.balance(userId)));
    }

    /** 内部入账（推广委托驳回退款等）：返回 { earned: true, balance } */
    @PostMapping("/wallet/internal/earn")
    public Result<Map<String, Object>> earn(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestBody Map<String, Object> body) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        Long userId = asLong(body == null ? null : body.get("userId"));
        Long coins = asLong(body == null ? null : body.get("coins"));
        if (userId == null || coins == null || coins <= 0) {
            return Result.error(400, "入账参数不合法");
        }
        String bizNo = body.get("bizNo") == null ? null : String.valueOf(body.get("bizNo"));
        String remark = body.get("remark") == null ? "内部入账" : String.valueOf(body.get("remark"));
        walletService.earn(userId, coins, bizNo, remark);
        return Result.success(Map.of("earned", true, "balance", walletService.balance(userId)));
    }
    private Long asLong(Object value) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        if (value != null && StringUtils.hasText(String.valueOf(value))) {
            try {
                return Long.parseLong(String.valueOf(value).trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
