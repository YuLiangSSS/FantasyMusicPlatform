package com.fantasy.user.service;

import com.fantasy.common.model.UserVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.user.dto.AdminUserVO;
import com.fantasy.user.dto.BindContactRequest;
import com.fantasy.user.dto.ChangePasswordRequest;
import com.fantasy.user.dto.EmailCodeResult;
import com.fantasy.user.dto.EmailLoginRequest;
import com.fantasy.user.dto.EmailRegisterRequest;
import com.fantasy.user.dto.ForgotPasswordRequest;
import com.fantasy.user.dto.LoginRequest;
import com.fantasy.user.dto.LoginResponse;
import com.fantasy.user.dto.RegisterRequest;
import com.fantasy.user.dto.SendEmailCodeRequest;
import com.fantasy.user.dto.SendSmsCodeRequest;
import com.fantasy.user.dto.SendVerifyCodeRequest;
import com.fantasy.user.dto.SmsCodeResult;
import com.fantasy.user.dto.SmsLoginRequest;
import com.fantasy.user.dto.SmsRegisterRequest;
import com.fantasy.user.dto.UpdateProfileRequest;
import com.fantasy.user.dto.VerifyCodeResult;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface UserService {

    LoginResponse register(RegisterRequest request);

    LoginResponse login(LoginRequest request);

    /** 后台管理员登录（SRS ACC-02）：仅 ADMIN，令牌 8 小时，写登录审计 */
    LoginResponse adminLogin(LoginRequest request);

    void logout(String authorizationHeader);

    void resetPassword(ForgotPasswordRequest request);

    UserVO getProfile(Long userId, boolean self);

    /** 批量获取用户公开信息（消息通知卡片补全发送人昵称/头像；邮箱/手机号按非本人脱敏） */
    List<UserVO> getProfiles(List<Long> ids, Long viewerId);

    /** 全量用户ID列表（管理员公告投放目标） */
    List<Long> allUserIds();

    UserVO updateProfile(Long userId, UpdateProfileRequest request);

    void changePassword(Long userId, ChangePasswordRequest request);

    String uploadAvatar(Long userId, MultipartFile file);

    /** 获取换绑手机号 / 邮箱的验证码 */
    VerifyCodeResult sendBindCode(Long userId, SendVerifyCodeRequest request);

    /** 校验验证码并换绑手机号 / 邮箱 */
    UserVO bindContact(Long userId, BindContactRequest request);

    /** 查询实名状态（SRS ACC-05） */
    com.fantasy.user.dto.RealNameVO getRealName(Long userId);

    /** 提交实名认证（SRS ACC-05） */
    com.fantasy.user.dto.RealNameVO submitRealName(Long userId, com.fantasy.user.dto.RealNameRequest request);

    /** 发送登录/注册短信验证码 */
    SmsCodeResult sendSmsCode(SendSmsCodeRequest request);

    /** 手机号 + 短信验证码登录（未注册时自动创建账号） */
    LoginResponse smsLogin(SmsLoginRequest request);

    /** 手机号 + 短信验证码注册 */
    LoginResponse smsRegister(SmsRegisterRequest request);

    /** 发送登录/注册邮箱验证码 */
    EmailCodeResult sendEmailCode(SendEmailCodeRequest request);

    /** 邮箱 + 验证码登录（未注册时自动创建账号） */
    LoginResponse emailLogin(EmailLoginRequest request);

    /** 邮箱 + 验证码注册 */
    LoginResponse emailRegister(EmailRegisterRequest request);

    /** 管理后台分页查询用户：keyword 模糊匹配用户名/昵称，status 过滤（NORMAL/BANNED/PERMANENT_BANNED） */
    PageResult<AdminUserVO> adminPageUsers(String keyword, String status, Integer page, Integer size);
}
