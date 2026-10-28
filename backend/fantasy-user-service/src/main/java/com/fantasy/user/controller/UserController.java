package com.fantasy.user.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.UserVO;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.dto.BindContactRequest;
import com.fantasy.user.dto.ChangePasswordRequest;
import com.fantasy.user.dto.NotificationSettingsVO;
import com.fantasy.user.dto.SendVerifyCodeRequest;
import com.fantasy.user.dto.UpdateNotificationSettingsRequest;
import com.fantasy.user.dto.UpdateProfileRequest;
import com.fantasy.user.dto.VerifyCodeResult;
import com.fantasy.user.service.UserService;
import com.fantasy.user.service.UserSettingsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 用户资料接口
 */
@Validated
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserSettingsService userSettingsService;

    /** 当前登录用户信息 */
    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.success(userService.getProfile(UserContext.requireUserId(), true));
    }

    /** 他人主页信息（邮箱/手机号脱敏） */
    @GetMapping("/profile/{id}")
    public Result<UserVO> profile(@PathVariable Long id) {
        return Result.success(userService.getProfile(id, false));
    }

    /** 批量获取用户公开信息（服务间调用：消息通知卡片补全发送人昵称/头像） */
    @PostMapping("/profile/batch")
    public Result<List<UserVO>> profilesBatch(@RequestBody List<Long> ids) {
        return Result.success(userService.getProfiles(ids, UserContext.getUserId()));
    }

    /** 管理员专用：全量用户ID列表（平台公告全量投放） */
    @GetMapping("/admin/user-ids")
    public Result<List<Long>> adminUserIds() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return Result.success(userService.allUserIds());
    }

    /** 修改资料：昵称 / 签名 / 头像 / 性别 / 生日 */
    @PutMapping("/profile")
    public Result<UserVO> updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return Result.success("资料已更新", userService.updateProfile(UserContext.requireUserId(), request));
    }

    /** 修改密码 */
    @PutMapping("/password")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(UserContext.requireUserId(), request);
        return Result.success("密码修改成功", null);
    }

    /** 隐私与安全：获取换绑手机号 / 邮箱的验证码 */
    @PostMapping("/security/code")
    public Result<VerifyCodeResult> sendBindCode(@Valid @RequestBody SendVerifyCodeRequest request) {
        return Result.success("验证码已发送", userService.sendBindCode(UserContext.requireUserId(), request));
    }

    /** 隐私与安全：校验验证码并换绑手机号 / 邮箱 */
    @PutMapping("/security/bind")
    public Result<UserVO> bindContact(@Valid @RequestBody BindContactRequest request) {
        return Result.success("绑定成功", userService.bindContact(UserContext.requireUserId(), request));
    }

    /** 消息通知偏好 */
    @GetMapping("/settings/notifications")
    public Result<NotificationSettingsVO> notificationSettings() {
        return Result.success(userSettingsService.getNotificationSettings(UserContext.requireUserId()));
    }

    /** 更新消息通知偏好（支持只传需要修改的开关） */
    @PutMapping("/settings/notifications")
    public Result<NotificationSettingsVO> updateNotificationSettings(
            @RequestBody UpdateNotificationSettingsRequest request) {
        return Result.success("设置已保存",
                userSettingsService.updateNotificationSettings(UserContext.requireUserId(), request));
    }

    /** 上传头像（本地对象存储目录，后续可替换为华为云 OBS） */
    @PostMapping("/avatar")
    public Result<Map<String, String>> uploadAvatar(@RequestParam("file") MultipartFile file) {
        String url = userService.uploadAvatar(UserContext.requireUserId(), file);
        return Result.success("头像上传成功", Map.of("avatarUrl", url));
    }
}
