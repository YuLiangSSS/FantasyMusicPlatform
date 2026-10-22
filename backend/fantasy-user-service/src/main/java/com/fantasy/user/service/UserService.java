package com.fantasy.user.service;

import com.fantasy.common.model.UserVO;
import com.fantasy.user.dto.BindContactRequest;
import com.fantasy.user.dto.ChangePasswordRequest;
import com.fantasy.user.dto.ForgotPasswordRequest;
import com.fantasy.user.dto.LoginRequest;
import com.fantasy.user.dto.LoginResponse;
import com.fantasy.user.dto.RegisterRequest;
import com.fantasy.user.dto.SendVerifyCodeRequest;
import com.fantasy.user.dto.UpdateProfileRequest;
import com.fantasy.user.dto.VerifyCodeResult;
import org.springframework.web.multipart.MultipartFile;

public interface UserService {

    LoginResponse register(RegisterRequest request);

    LoginResponse login(LoginRequest request);

    void logout(String authorizationHeader);

    void resetPassword(ForgotPasswordRequest request);

    UserVO getProfile(Long userId, boolean self);

    UserVO updateProfile(Long userId, UpdateProfileRequest request);

    void changePassword(Long userId, ChangePasswordRequest request);

    String uploadAvatar(Long userId, MultipartFile file);

    /** 获取换绑手机号 / 邮箱的验证码 */
    VerifyCodeResult sendBindCode(Long userId, SendVerifyCodeRequest request);

    /** 校验验证码并换绑手机号 / 邮箱 */
    UserVO bindContact(Long userId, BindContactRequest request);
}
