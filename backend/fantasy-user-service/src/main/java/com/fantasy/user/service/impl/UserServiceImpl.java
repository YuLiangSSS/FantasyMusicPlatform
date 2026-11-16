package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.UserVO;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.security.JwtUser;
import com.fantasy.common.security.JwtUtil;
import com.fantasy.common.security.JwtProperties;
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
import com.fantasy.user.constant.VerifyChannel;
import com.fantasy.user.entity.User;
import com.fantasy.user.mapper.UserMapper;
import com.fantasy.user.service.EmailCodeService;
import com.fantasy.user.service.SmsCodeService;
import com.fantasy.user.service.UserService;
import com.fantasy.user.service.SensitiveCheckService;
import com.fantasy.user.service.VerificationCodeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private static final long MAX_AVATAR_SIZE = 5L * 1024 * 1024;

    /** 对外用户 ID（user_no）取值范围：8 位数字，10000000 - 99999999 */
    private static final int USER_NO_BASE = 10_000_000;
    private static final int USER_NO_BOUND = 90_000_000;
    private static final int USER_NO_MAX_RETRY = 20;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserMapper userMapper;
    private final SensitiveCheckService sensitiveCheckService;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final StringRedisTemplate redisTemplate;
    private final VerificationCodeService verificationCodeService;
    private final SmsCodeService smsCodeService;
    private final EmailCodeService emailCodeService;
    private final JwtProperties jwtProperties;
    private final com.fantasy.user.service.AuditLogService auditLogService;
    private final com.fantasy.user.service.CryptoService cryptoService;

    /** 连续登录失败次数阈值（ACC-01：错误 5 次锁 10 分钟） */
    private static final int LOGIN_FAIL_LIMIT = 5;
    /** 登录锁定时长（分钟） */
    private static final int LOGIN_LOCK_MINUTES = 10;
    /** 登录失败计数窗口（分钟）：10 分钟内累计失败 5 次即锁定 */
    private static final int LOGIN_FAIL_WINDOW_MINUTES = 10;

    @Value("${fantasy.upload.dir:./uploads}")
    private String uploadDir;

    @Value("${fantasy.upload.url-prefix:/uploads}")
    private String urlPrefix;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginResponse register(RegisterRequest request) {
        String username = request.getUsername().trim();
        if (existsByColumn("username", username, null)) {
            throw BizException.of(ErrorCode.USERNAME_EXISTS);
        }
        String email = normalize(request.getEmail());
        String phone = normalize(request.getPhone());
        if (email != null && existsByColumn("email", email, null)) {
            throw BizException.of(ErrorCode.EMAIL_EXISTS);
        }
        if (phone != null && existsByColumn("phone", phone, null)) {
            throw BizException.of(ErrorCode.PHONE_EXISTS);
        }

        User user = new User();
        user.setUsername(username);
        user.setUserNo(generateUserNo());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setPasswordSet(1);
        user.setNickname(StringUtils.hasText(request.getNickname()) ? request.getNickname().trim() : username);
        user.setEmail(email);
        user.setPhone(phone);
        user.setGender("UNKNOWN");
        user.setSignature("这个人还没有留下签名，先听首歌吧～");
        user.setRole(CommonConstants.ROLE_USER);
        user.setStatus(CommonConstants.STATUS_NORMAL);
        user.setWarningCount(0);
        // 新用户注册赠送 3 天体验 VIP（Story 71182788）
        applyExperienceVip(user);
        userMapper.insert(user);
        log.info("[注册成功] id={} username={} vipExpireTime={}",
                user.getId(), username, user.getVipExpireTime());
        return buildLoginResponse(user);
    }

    @Override
    public LoginResponse login(LoginRequest request) {
        return doLogin(request, false);
    }

    @Override
    public LoginResponse adminLogin(LoginRequest request) {
        return doLogin(request, true);
    }

    /**
     * 前台 / 后台统一登录流程。
     *
     * @param adminOnly true 表示后台登录：账号必须为管理员，令牌有效期 8 小时
     */
    private LoginResponse doLogin(LoginRequest request, boolean adminOnly) {
        String account = request.getAccount().trim();
        // ACC-01：登录失败锁定（按账号计数，10 分钟内累计 5 次锁 10 分钟）
        String lockKey = RedisKeys.loginLock(loginAccountKey(account));
        if (Boolean.TRUE.equals(redisTemplate.hasKey(lockKey))) {
            Long ttl = redisTemplate.getExpire(lockKey, TimeUnit.MINUTES);
            throw new BizException(ErrorCode.PASSWORD_ERROR.getCode(),
                    "密码错误次数过多，账号已锁定，请 " + Math.max(1, ttl == null ? LOGIN_LOCK_MINUTES : ttl) + " 分钟后再试");
        }

        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .and(w -> w.eq(User::getUsername, account)
                        .or().eq(User::getEmail, account)
                        .or().eq(User::getPhone, account))
                .last("limit 1"));
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            recordLoginFail(account);
            throw BizException.of(ErrorCode.PASSWORD_ERROR);
        }
        clearLoginFail(account);
        checkAccountStatus(user);

        if (adminOnly) {
            // ACC-02：后台登录仅允许管理员；创作者（ARTIST）按需求可进后台内容区，但平台后台登录仍以管理员为主
            if (!CommonConstants.ROLE_ADMIN.equals(user.getRole())) {
                throw new BizException(ErrorCode.FORBIDDEN.getCode(), "该账号无后台登录权限");
            }
            auditLogService.recordBy(user.getId(), user.getUsername(), "LOGIN_ADMIN", "USER", user.getId(),
                    "后台管理员登录");
        }
        return buildLoginResponse(user, Boolean.TRUE.equals(request.getRememberMe()), adminOnly);
    }

    /** 对账号做归一化，避免大小写/空格绕过失败计数 */
    private String loginAccountKey(String account) {
        return account.trim().toLowerCase(Locale.ROOT);
    }

    private void recordLoginFail(String account) {
        String key = RedisKeys.loginFail(loginAccountKey(account));
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            redisTemplate.expire(key, LOGIN_FAIL_WINDOW_MINUTES, TimeUnit.MINUTES);
        }
        if (count != null && count >= LOGIN_FAIL_LIMIT) {
            redisTemplate.opsForValue().set(RedisKeys.loginLock(loginAccountKey(account)), "1",
                    LOGIN_LOCK_MINUTES, TimeUnit.MINUTES);
            redisTemplate.delete(key);
        }
    }

    private void clearLoginFail(String account) {
        redisTemplate.delete(RedisKeys.loginFail(loginAccountKey(account)));
    }

    @Override
    public void logout(String authorizationHeader) {
        JwtUser jwtUser = jwtUtil.parse(authorizationHeader);
        if (jwtUser == null || jwtUser.getJti() == null) {
            return;
        }
        long remain = JwtUtil.remainingSeconds(jwtUser.getExpireAt());
        if (remain > 0) {
            redisTemplate.opsForValue().set(RedisKeys.tokenBlacklist(jwtUser.getJti()), "1", remain, TimeUnit.SECONDS);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(ForgotPasswordRequest request) {
        String account = request.getAccount().trim();
        String email = normalizeEmail(request.getEmail());
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .and(w -> w.eq(User::getUsername, account).or().eq(User::getEmail, account))
                .last("limit 1"));
        // 统一用同一条提示，避免把接口变成「账号是否存在」的枚举器
        if (user == null || !StringUtils.hasText(user.getEmail())
                || !user.getEmail().equalsIgnoreCase(email)) {
            throw new BizException(ErrorCode.EMAIL_NOT_MATCH.getCode(), "账号与绑定邮箱不匹配");
        }
        // 关键校验：必须持有发送到绑定邮箱的验证码，否则任何人都能凭「账号 + 邮箱」重置密码
        emailCodeService.verify(email, request.getCode().trim());

        User update = new User();
        update.setId(user.getId());
        update.setPassword(passwordEncoder.encode(request.getNewPassword()));
        update.setPasswordSet(1);
        // ACC-04：找回密码同样使旧令牌失效
        int newVersion = (user.getTokenVersion() == null ? 0 : user.getTokenVersion()) + 1;
        update.setTokenVersion(newVersion);
        userMapper.updateById(update);
        redisTemplate.opsForValue().set(RedisKeys.tokenVersion(user.getId()), String.valueOf(newVersion),
                7, TimeUnit.DAYS);
        log.info("[找回密码] userId={} 邮箱验证码校验通过，密码已重置", user.getId());
    }

    @Override
    public UserVO getProfile(Long userId, boolean self) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        return toVO(user, self);
    }

    @Override
    public List<UserVO> getProfiles(List<Long> ids, Long viewerId) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Long> normalized = ids.stream().filter(Objects::nonNull).distinct().toList();
        if (normalized.isEmpty()) {
            return List.of();
        }
        return userMapper.selectBatchIds(normalized).stream()
                .map(user -> toVO(user, Objects.equals(user.getId(), viewerId)))
                .toList();
    }

    @Override
    public List<Long> allUserIds() {
        return userMapper.selectList(new LambdaQueryWrapper<User>().select(User::getId))
                .stream().map(User::getId).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserVO updateProfile(Long userId, UpdateProfileRequest request) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        // 敏感词过滤（SRS BR-08）：昵称与签名
        sensitiveCheckService.check(userId, "PROFILE", request.getNickname(), request.getSignature());
        User update = new User();
        update.setId(userId);
        if (StringUtils.hasText(request.getNickname())) {
            String nickname = request.getNickname().trim();
            // ACC-03：昵称全站唯一
            if (existsByColumn("nickname", nickname, userId)) {
                throw new BizException("该昵称已被使用，请换一个");
            }
            update.setNickname(nickname);
        }
        if (request.getSignature() != null) {
            update.setSignature(request.getSignature().trim());
        }
        if (StringUtils.hasText(request.getGender())) {
            update.setGender(request.getGender());
        }
        if (request.getBirthday() != null) {
            update.setBirthday(request.getBirthday());
        }
        userMapper.updateById(update);
        return toVO(userMapper.selectById(userId), true);
    }

    @Override
    public VerifyCodeResult sendBindCode(Long userId, SendVerifyCodeRequest request) {
        VerifyChannel channel = requireChannel(request.getChannel());
        User user = requireUser(userId);
        String target = normalizeTarget(channel, request.getTarget());
        if (isSameContact(channel, target, user)) {
            throw BizException.of(ErrorCode.CONTACT_NOT_CHANGED);
        }
        checkContactAvailable(channel, target, userId);
        return verificationCodeService.send(userId, channel, target);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserVO bindContact(Long userId, BindContactRequest request) {
        VerifyChannel channel = requireChannel(request.getChannel());
        User user = requireUser(userId);
        String target = normalizeTarget(channel, request.getTarget());
        if (isSameContact(channel, target, user)) {
            throw BizException.of(ErrorCode.CONTACT_NOT_CHANGED);
        }
        verificationCodeService.verify(userId, channel, target, request.getCode().trim());
        // 验证码校验通过后再做一次唯一性检查，避免并发下重复绑定
        checkContactAvailable(channel, target, userId);

        User update = new User();
        update.setId(userId);
        if (channel == VerifyChannel.EMAIL) {
            update.setEmail(target);
        } else {
            update.setPhone(target);
        }
        userMapper.updateById(update);
        log.info("[换绑成功] userId={} channel={} target={}", userId, channel.name(),
                VerificationCodeServiceImpl.mask(channel, target));
        return toVO(userMapper.selectById(userId), true);
    }

    @Override
    public com.fantasy.user.dto.RealNameVO getRealName(Long userId) {
        User user = requireUser(userId);
        com.fantasy.user.dto.RealNameVO vo = new com.fantasy.user.dto.RealNameVO();
        boolean verified = StringUtils.hasText(user.getRealName());
        vo.setVerified(verified);
        if (verified) {
            vo.setRealName(user.getRealName());
            vo.setMaskedIdCardNo(maskIdCard(cryptoService.decrypt(user.getIdCardNoEnc())));
        }
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public com.fantasy.user.dto.RealNameVO submitRealName(Long userId, com.fantasy.user.dto.RealNameRequest request) {
        User user = requireUser(userId);
        if (StringUtils.hasText(user.getRealName())) {
            throw new BizException("已完成实名认证，如需变更请联系客服");
        }
        User update = new User();
        update.setId(userId);
        update.setRealName(request.getRealName().trim());
        // 证件号 AES 加密入库
        update.setIdCardNoEnc(cryptoService.encrypt(request.getIdCardNo().trim().toUpperCase(Locale.ROOT)));
        userMapper.updateById(update);
        log.info("[实名认证] userId={} 已完成实名", userId);
        return getRealName(userId);
    }

    private String maskIdCard(String idCardNo) {
        if (!StringUtils.hasText(idCardNo) || idCardNo.length() < 8) {
            return idCardNo == null ? "" : idCardNo;
        }
        return idCardNo.substring(0, 3) + "***********"
                + idCardNo.substring(idCardNo.length() - 4);
    }

    @Override
    public SmsCodeResult sendSmsCode(SendSmsCodeRequest request) {
        String phone = normalizePhone(request.getPhone());
        String scene = StringUtils.hasText(request.getScene()) ? request.getScene() : "LOGIN";
        User existing = findByPhone(phone);
        if ("REGISTER".equals(scene) && existing != null) {
            throw new BizException(ErrorCode.PHONE_EXISTS.getCode(), "该手机号已注册，请直接登录");
        }
        if (existing != null) {
            // 已注册手机号在登录场景下也要先校验账号状态
            checkAccountStatus(existing);
        }
        return smsCodeService.send(phone);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginResponse smsLogin(SmsLoginRequest request) {
        String phone = normalizePhone(request.getPhone());
        smsCodeService.verify(phone, request.getCode().trim());

        User user = findByPhone(phone);
        boolean created = false;
        if (user == null) {
            user = createPhoneUser(phone, null);
            created = true;
        }
        checkAccountStatus(user);
        LoginResponse response = buildLoginResponse(user);
        response.setNewUser(created);
        log.info("[短信登录] phone={} userId={} newUser={}", maskPhone(phone), user.getId(), created);
        return response;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginResponse smsRegister(SmsRegisterRequest request) {
        String phone = normalizePhone(request.getPhone());
        smsCodeService.verify(phone, request.getCode().trim());
        if (findByPhone(phone) != null) {
            throw new BizException(ErrorCode.PHONE_EXISTS.getCode(), "该手机号已注册，请直接登录");
        }
        User user = createPhoneUser(phone, request.getNickname());
        LoginResponse response = buildLoginResponse(user);
        response.setNewUser(true);
        log.info("[短信注册] phone={} userId={}", maskPhone(phone), user.getId());
        return response;
    }

    @Override
    public EmailCodeResult sendEmailCode(SendEmailCodeRequest request) {
        String email = normalizeEmail(request.getEmail());
        String scene = StringUtils.hasText(request.getScene()) ? request.getScene() : "LOGIN";
        User existing = findByEmail(email);
        if ("REGISTER".equals(scene) && existing != null) {
            throw new BizException(ErrorCode.EMAIL_EXISTS.getCode(), "该邮箱已注册，请直接登录");
        }
        if (existing != null) {
            // 已注册邮箱在登录场景下也要先校验账号状态
            checkAccountStatus(existing);
        }
        String sceneLabel = "REGISTER".equals(scene) ? "注册" : ("RESET".equals(scene) ? "找回密码" : "登录");
        return emailCodeService.send(email, sceneLabel);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginResponse emailLogin(EmailLoginRequest request) {
        String email = normalizeEmail(request.getEmail());
        emailCodeService.verify(email, request.getCode().trim());

        User user = findByEmail(email);
        boolean created = false;
        if (user == null) {
            user = createEmailUser(email, null);
            created = true;
        }
        checkAccountStatus(user);
        LoginResponse response = buildLoginResponse(user);
        response.setNewUser(created);
        log.info("[邮箱登录] email={} userId={} newUser={}", maskEmail(email), user.getId(), created);
        return response;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LoginResponse emailRegister(EmailRegisterRequest request) {
        String email = normalizeEmail(request.getEmail());
        emailCodeService.verify(email, request.getCode().trim());
        if (findByEmail(email) != null) {
            throw new BizException(ErrorCode.EMAIL_EXISTS.getCode(), "该邮箱已注册，请直接登录");
        }
        User user = createEmailUser(email, request.getNickname());
        LoginResponse response = buildLoginResponse(user);
        response.setNewUser(true);
        log.info("[邮箱注册] email={} userId={}", maskEmail(email), user.getId());
        return response;
    }

    @Override
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        // 短信/邮箱验证码自动建号的账号从来没设置过密码（password 列只是随机占位），
        // 这类账号第一次设置密码不应该要求「原密码」——否则用户被永久卡住
        boolean passwordSet = user.getPasswordSet() == null
                ? StringUtils.hasText(user.getPassword())
                : user.getPasswordSet() == 1;
        if (passwordSet) {
            if (!StringUtils.hasText(request.getOldPassword())) {
                throw new BizException("请输入原密码");
            }
            if (!passwordEncoder.matches(request.getOldPassword(), user.getPassword())) {
                throw BizException.of(ErrorCode.OLD_PASSWORD_ERROR);
            }
            // ACC-04：新密码不能与原密码相同
            if (passwordEncoder.matches(request.getNewPassword(), user.getPassword())) {
                throw new BizException("新密码不能与原密码相同");
            }
        }
        User update = new User();
        update.setId(userId);
        update.setPassword(passwordEncoder.encode(request.getNewPassword()));
        update.setPasswordSet(1);
        // ACC-04：改密后令牌版本自增，旧 JWT 立即失效（强制重新登录）
        int newVersion = (user.getTokenVersion() == null ? 0 : user.getTokenVersion()) + 1;
        update.setTokenVersion(newVersion);
        userMapper.updateById(update);
        redisTemplate.opsForValue().set(RedisKeys.tokenVersion(userId), String.valueOf(newVersion),
                7, TimeUnit.DAYS);
    }

    @Override
    public String uploadAvatar(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的图片");
        }
        if (file.getSize() > MAX_AVATAR_SIZE) {
            throw BizException.of(ErrorCode.FILE_TOO_LARGE);
        }
        String ext = allowedExtension(file.getContentType());
        if (ext == null) {
            throw BizException.of(ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }

        Path baseDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path avatarDir = baseDir.resolve("avatar");
        String filename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Files.createDirectories(avatarDir);
            file.transferTo(avatarDir.resolve(filename).toFile());
        } catch (IOException e) {
            log.error("[头像上传失败] userId={}", userId, e);
            throw new BizException("图片保存失败，请稍后再试");
        }
        String url = urlPrefix + "/avatar/" + filename;

        User update = new User();
        update.setId(userId);
        update.setAvatarUrl(url);
        userMapper.updateById(update);
        deleteOldAvatar(baseDir, user.getAvatarUrl());
        return url;
    }

    private void deleteOldAvatar(Path baseDir, String oldUrl) {
        if (!StringUtils.hasText(oldUrl) || !oldUrl.startsWith(urlPrefix + "/avatar/")) {
            return;
        }
        try {
            Path old = baseDir.resolve("avatar").resolve(oldUrl.substring((urlPrefix + "/avatar/").length()))
                    .normalize();
            if (old.startsWith(baseDir.resolve("avatar")) && Files.exists(old)) {
                Files.delete(old);
            }
        } catch (IOException e) {
            log.warn("[旧头像清理失败] {}", oldUrl);
        }
    }

    private String allowedExtension(String contentType) {
        if (contentType == null) {
            return null;
        }
        return switch (contentType.toLowerCase()) {
            case "image/jpeg", "image/jpg" -> "jpg";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            case "image/gif" -> "gif";
            default -> null;
        };
    }

    private void checkAccountStatus(User user) {
        // 申诉系统：封禁用户允许登录（受限会话），由网关 + Redis 封禁集合拦截除申诉外的接口，
        // 前端在登录后强制跳转封禁提示/申诉页。仅保留过期自动解封。
        if (CommonConstants.STATUS_PERMANENT_BANNED.equals(user.getStatus())) {
            return;
        }
        if (CommonConstants.STATUS_BANNED.equals(user.getStatus())) {
            if (user.getBanEndTime() != null && user.getBanEndTime().isBefore(LocalDateTime.now())) {
                User update = new User();
                update.setId(user.getId());
                update.setStatus(CommonConstants.STATUS_NORMAL);
                update.setBanEndTime(null);
                userMapper.updateById(update);
                // 同步清理 Redis 封禁缓存（ZSET 里 score 已过期时网关本就会放行，这里顺手清掉脏数据）
                redisTemplate.opsForZSet().remove(RedisKeys.BANNED_USERS, String.valueOf(user.getId()));
                redisTemplate.delete(RedisKeys.banInfo(user.getId()));
                return;
            }
            // 尚在封禁期内：放行登录，前端跳转申诉页
            return;
        }
    }

    private LoginResponse buildLoginResponse(User user) {
        return buildLoginResponse(user, false, false);
    }

    private LoginResponse buildLoginResponse(User user, boolean rememberMe, boolean adminOnly) {
        int tokenVersion = user.getTokenVersion() == null ? 0 : user.getTokenVersion();
        long expireMillis;
        if (adminOnly) {
            expireMillis = jwtProperties.getAdminExpireHours() * 60L * 60L * 1000L;
        } else if (rememberMe) {
            expireMillis = jwtProperties.getRememberExpireHours() * 60L * 60L * 1000L;
        } else {
            expireMillis = jwtProperties.getExpireHours() * 60L * 60L * 1000L;
        }
        String token = jwtUtil.createToken(user.getId(), user.getUsername(), user.getRole(),
                UUID.randomUUID().toString().replace("-", ""), tokenVersion, expireMillis);
        // 同步令牌版本到 Redis：网关按此值判定旧令牌是否失效（ACC-04）
        redisTemplate.opsForValue().set(RedisKeys.tokenVersion(user.getId()), String.valueOf(tokenVersion),
                7, TimeUnit.DAYS);
        LoginResponse response = new LoginResponse(token, expireMillis / 1000, toVO(user, true));
        return response;
    }

    private UserVO toVO(User user, boolean self) {
        UserVO vo = new UserVO();
        BeanUtils.copyProperties(user, vo);
        // 以 password_set 为准：验证码建号的账号虽然有一个随机 BCrypt 占位密码，但用户从未设置过，
        // 前端据此展示「设置登录密码」而不是「修改登录密码」
        vo.setHasPassword(user.getPasswordSet() == null
                ? StringUtils.hasText(user.getPassword())
                : user.getPasswordSet() == 1);
        if (!self) {
            vo.setEmail(maskEmail(user.getEmail()));
            vo.setPhone(maskPhone(user.getPhone()));
            vo.setBirthday(null);
        }
        return vo;
    }

    private String maskEmail(String email) {
        if (!StringUtils.hasText(email) || !email.contains("@")) {
            return email;
        }
        int at = email.indexOf('@');
        String name = email.substring(0, at);
        String prefix = name.length() <= 1 ? name : name.substring(0, 1) + "***";
        return prefix + email.substring(at);
    }

    private String maskPhone(String phone) {
        if (!StringUtils.hasText(phone) || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private boolean existsByColumn(String column, String value, Long excludeId) {
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        switch (column) {
            case "username" -> wrapper.eq(User::getUsername, value);
            case "email" -> wrapper.eq(User::getEmail, value);
            case "phone" -> wrapper.eq(User::getPhone, value);
            case "nickname" -> wrapper.eq(User::getNickname, value);
            default -> throw new IllegalArgumentException("unsupported column " + column);
        }
        if (excludeId != null) {
            wrapper.ne(User::getId, excludeId);
        }
        return userMapper.selectCount(wrapper) > 0;
    }

    private String normalize(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String normalizePhone(String phone) {
        return phone == null ? "" : phone.trim();
    }

    private User findByPhone(String phone) {
        return userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getPhone, phone)
                .last("limit 1"));
    }

    /** 短信快捷注册：用户名按 u+手机号 生成，重复时追加序号 */
    private User createPhoneUser(String phone, String nickname) {
        User user = new User();
        user.setUsername(uniquePhoneUsername(phone));
        user.setUserNo(generateUserNo());
        // 短信登录账号不暴露密码，写入随机 BCrypt 值；password_set=0 表示用户从未设置过密码，
        // 「隐私与安全」页可以直接设置（不需要原密码）
        user.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setPasswordSet(0);
        user.setNickname(StringUtils.hasText(nickname)
                ? nickname.trim()
                : "星友" + phone.substring(phone.length() - 4));
        user.setPhone(phone);
        user.setGender("UNKNOWN");
        user.setSignature("这个人还没有留下签名，先听首歌吧～");
        user.setRole(CommonConstants.ROLE_USER);
        user.setStatus(CommonConstants.STATUS_NORMAL);
        user.setWarningCount(0);
        // 短信建号（登录自动注册 / 短信注册）同样赠送 3 天体验 VIP（Story 71182788）
        applyExperienceVip(user);
        userMapper.insert(user);
        return user;
    }

    /** 新用户赠送 3 天体验 VIP（Story 71182788）：vipType=EXPERIENCE，到期时间 = 当前时间 + 3 天 */
    private void applyExperienceVip(User user) {
        user.setVipType("EXPERIENCE");
        user.setVipExpireTime(LocalDateTime.now().plusDays(3));
    }

    /**
     * 生成对外用户 ID（user_no）：8 位数字，创建账号时自动分配。
     *
     * <p>用 SecureRandom 而不是自增，避免别人从 ID 推算出平台有多少用户；
     * 命中已存在的号码时重新抽（8 位空间 9000 万，实际几乎不会重试）。
     * 库里还有 uk_user_no 唯一索引兜底。</p>
     */
    private String generateUserNo() {
        for (int i = 0; i < USER_NO_MAX_RETRY; i++) {
            String candidate = String.valueOf(USER_NO_BASE + RANDOM.nextInt(USER_NO_BOUND));
            boolean taken = userMapper.selectCount(new LambdaQueryWrapper<User>()
                    .eq(User::getUserNo, candidate)) > 0;
            if (!taken) {
                return candidate;
            }
        }
        log.error("[用户ID] 连续 {} 次生成都撞号，请检查 uk_user_no 数据", USER_NO_MAX_RETRY);
        throw new BizException(5005, "用户ID生成失败，请稍后重试");
    }

    private String uniquePhoneUsername(String phone) {
        String base = "u" + phone;
        String candidate = base;
        int suffix = 0;
        while (existsByColumn("username", candidate, null)) {
            candidate = base + (++suffix);
        }
        return candidate;
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private User findByEmail(String email) {
        return userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getEmail, email)
                .last("limit 1"));
    }

    /** 邮箱快捷注册：用户名取邮箱前缀（仅字母数字下划线），重复时追加序号 */
    private User createEmailUser(String email, String nickname) {
        User user = new User();
        user.setUsername(uniqueEmailUsername(email));
        user.setUserNo(generateUserNo());
        // 邮箱登录账号不暴露密码，写入随机 BCrypt 值；password_set=0 表示从未设置过密码
        user.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        user.setPasswordSet(0);
        user.setNickname(StringUtils.hasText(nickname) ? nickname.trim() : defaultEmailNickname(email));
        user.setEmail(email);
        user.setGender("UNKNOWN");
        user.setSignature("这个人还没有留下签名，先听首歌吧～");
        user.setRole(CommonConstants.ROLE_USER);
        user.setStatus(CommonConstants.STATUS_NORMAL);
        user.setWarningCount(0);
        // 邮箱建号（登录自动注册 / 邮箱注册）同样赠送 3 天体验 VIP（Story 71182788）
        applyExperienceVip(user);
        userMapper.insert(user);
        return user;
    }

    private String uniqueEmailUsername(String email) {
        String local = email.substring(0, email.indexOf('@')).replaceAll("[^a-zA-Z0-9_]", "");
        if (local.length() < 3) {
            local = "star" + UUID.randomUUID().toString().replace("-", "").substring(0, 4);
        }
        String base = local.length() > 16 ? local.substring(0, 16) : local;
        String candidate = base;
        int suffix = 0;
        while (existsByColumn("username", candidate, null)) {
            candidate = base + (++suffix);
        }
        return candidate;
    }

    private String defaultEmailNickname(String email) {
        String local = email.substring(0, email.indexOf('@'));
        if (!StringUtils.hasText(local)) {
            local = "星友" + UUID.randomUUID().toString().replace("-", "").substring(0, 4);
        }
        return local.length() > 20 ? local.substring(0, 20) : local;
    }

    private VerifyChannel requireChannel(String raw) {
        VerifyChannel channel = VerifyChannel.parse(raw);
        if (channel == null) {
            throw BizException.of(ErrorCode.CONTACT_CHANNEL_UNSUPPORTED);
        }
        return channel;
    }

    private User requireUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        return user;
    }

    /** 邮箱统一小写存储，手机号去除空格；格式由验证码服务统一校验 */
    private String normalizeTarget(VerifyChannel channel, String raw) {
        String value = raw == null ? "" : raw.trim();
        return channel == VerifyChannel.EMAIL ? value.toLowerCase(Locale.ROOT) : value;
    }

    private boolean isSameContact(VerifyChannel channel, String target, User user) {
        String current = channel == VerifyChannel.EMAIL ? user.getEmail() : user.getPhone();
        if (!StringUtils.hasText(current)) {
            return false;
        }
        return channel == VerifyChannel.EMAIL
                ? current.equalsIgnoreCase(target)
                : current.equals(target);
    }

    private void checkContactAvailable(VerifyChannel channel, String target, Long userId) {
        boolean exists = channel == VerifyChannel.EMAIL
                ? existsByColumn("email", target, userId)
                : existsByColumn("phone", target, userId);
        if (exists) {
            throw BizException.of(channel == VerifyChannel.EMAIL ? ErrorCode.EMAIL_EXISTS : ErrorCode.PHONE_EXISTS);
        }
    }

    @Override
    public PageResult<AdminUserVO> adminPageUsers(String keyword, String status, Integer page, Integer size) {
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 ? 10 : Math.min(size, 50);
        LambdaQueryWrapper<User> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            qw.and(w -> w.like(User::getUsername, kw).or().like(User::getNickname, kw));
        }
        if (StringUtils.hasText(status)) {
            qw.eq(User::getStatus, status);
        }
        qw.orderByDesc(User::getCreateTime);
        IPage<User> pg = userMapper.selectPage(new Page<>(p, s), qw);
        List<AdminUserVO> records = pg.getRecords().stream().map(user -> {
            AdminUserVO vo = new AdminUserVO();
            BeanUtils.copyProperties(user, vo);
            return vo;
        }).toList();
        return PageResult.of(records, pg.getTotal(), p, s);
    }
}
