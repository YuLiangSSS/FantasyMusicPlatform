package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.NotificationInternalRequest;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.client.NotificationInternalGateway;
import com.fantasy.user.dto.AppealCreateRequest;
import com.fantasy.user.dto.AppealHandleRequest;
import com.fantasy.user.dto.AppealVO;
import com.fantasy.user.dto.BanInfoVO;
import com.fantasy.user.dto.BanRequest;
import com.fantasy.user.entity.Appeal;
import com.fantasy.user.entity.User;
import com.fantasy.user.entity.UserBanRecord;
import com.fantasy.user.mapper.AppealMapper;
import com.fantasy.user.mapper.UserBanRecordMapper;
import com.fantasy.user.mapper.UserMapper;
import com.fantasy.user.service.AppealService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 封禁申诉服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppealServiceImpl implements AppealService {

    private static final long MAX_EVIDENCE_SIZE = 5L * 1024 * 1024;
    private static final int MAX_EVIDENCE_COUNT = 3;
    private static final long ADMIN_IDS_TTL_MIN = 5;

    /** 通知类型 / 分类常量（与 library-service NotificationConstants 对齐，跨模块不共享常量） */
    private static final String TYPE_ADMIN_APPEAL = "admin_appeal";
    private static final String TYPE_APPEAL = "appeal";
    private static final String CATEGORY_ADMIN = "admin";
    private static final String CATEGORY_SYSTEM = "system";

    private final AppealMapper appealMapper;
    private final UserMapper userMapper;
    private final UserBanRecordMapper banRecordMapper;
    private final StringRedisTemplate redisTemplate;
    private final NotificationInternalGateway notificationGateway;
    private final ObjectMapper objectMapper;

    @Value("${fantasy.upload.dir:./uploads}")
    private String uploadDir;

    @Value("${fantasy.upload.url-prefix:/uploads}")
    private String urlPrefix;

    @Override
    public BanInfoVO banInfo(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        BanInfoVO vo = new BanInfoVO();
        vo.setStatus(user.getStatus());
        vo.setBanEndTime(user.getBanEndTime());

        Map<Object, Object> hash = redisTemplate.opsForHash().entries(RedisKeys.banInfo(userId));
        if (!hash.isEmpty()) {
            Object reason = hash.get("reason");
            Object days = hash.get("days");
            vo.setBanReason(reason == null ? null : reason.toString());
            if (days != null) {
                try {
                    vo.setDays(Integer.parseInt(days.toString()));
                } catch (NumberFormatException ignore) {
                }
            }
        }
        // 兜底：Redis 丢失时从用户表还原封禁原因
        if (!StringUtils.hasText(vo.getBanReason())) {
            // 封禁原因不在用户表，留空由前端展示默认文案
        }
        return vo;
    }

    @Override
    public String uploadEvidence(Long userId, MultipartFile file) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的凭证图片");
        }
        if (file.getSize() > MAX_EVIDENCE_SIZE) {
            throw BizException.of(ErrorCode.FILE_TOO_LARGE);
        }
        String ext = allowedExtension(file.getContentType());
        if (ext == null) {
            throw BizException.of(ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }
        Path baseDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path evidenceDir = baseDir.resolve("appeal");
        String filename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Files.createDirectories(evidenceDir);
            file.transferTo(evidenceDir.resolve(filename).toFile());
        } catch (IOException e) {
            log.error("[申诉凭证上传失败] userId={}", userId, e);
            throw new BizException("图片保存失败，请稍后再试");
        }
        return urlPrefix + "/appeal/" + filename;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AppealVO submitAppeal(Long userId, AppealCreateRequest request) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        boolean banned = CommonConstants.STATUS_BANNED.equals(user.getStatus())
                || CommonConstants.STATUS_PERMANENT_BANNED.equals(user.getStatus());
        if (!banned) {
            throw BizException.of(ErrorCode.APPEAL_NOT_BANNED);
        }

        String reason = request.getReason() == null ? "" : request.getReason().trim();
        if (reason.length() < 10 || reason.length() > 500) {
            throw BizException.of(ErrorCode.APPEAL_REASON_INVALID);
        }
        List<String> evidenceUrls = request.getEvidenceUrls() == null ? List.of() : request.getEvidenceUrls();
        if (evidenceUrls.size() > MAX_EVIDENCE_COUNT) {
            throw new BizException("凭证图片最多上传 " + MAX_EVIDENCE_COUNT + " 张");
        }

        // 已有 PENDING 申诉则拒绝
        Long pending = appealMapper.selectCount(new LambdaQueryWrapper<Appeal>()
                .eq(Appeal::getUserId, userId)
                .eq(Appeal::getStatus, "PENDING"));
        if (pending != null && pending > 0) {
            throw BizException.of(ErrorCode.APPEAL_PENDING_EXISTS);
        }

        // 从 Redis 取封禁原因快照
        Map<Object, Object> banHash = redisTemplate.opsForHash().entries(RedisKeys.banInfo(userId));
        Object banReason = banHash.get("reason");
        String banReasonStr = banReason == null ? null : banReason.toString();

        Appeal appeal = new Appeal();
        appeal.setUserId(userId);
        appeal.setBanReason(banReasonStr);
        appeal.setReason(reason);
        appeal.setEvidenceUrls(toEvidenceJson(evidenceUrls));
        appeal.setStatus("PENDING");
        appealMapper.insert(appeal);

        // 通知所有管理员（admin_appeal 待办，category=admin，不进普通用户消息列表）
        List<Long> adminIds = getAdminIds();
        if (!adminIds.isEmpty()) {
            NotificationInternalRequest n = new NotificationInternalRequest();
            n.setReceiverIds(adminIds);
            n.setReceiverRole(CommonConstants.ROLE_ADMIN);
            n.setType(TYPE_ADMIN_APPEAL);
            n.setCategory(CATEGORY_ADMIN);
            n.setTitle("新申诉待办");
            String display = StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
            n.setContent("用户「" + display + "」提交了一条封禁申诉，请尽快处理");
            n.setBizId(appeal.getId());
            notificationGateway.createBatch(n);
        }
        return toVO(appeal, user, null);
    }

    @Override
    public List<AppealVO> myAppeals(Long userId) {
        List<Appeal> list = appealMapper.selectList(new LambdaQueryWrapper<Appeal>()
                .eq(Appeal::getUserId, userId)
                .orderByDesc(Appeal::getCreateTime));
        if (list.isEmpty()) {
            return List.of();
        }
        User user = userMapper.selectById(userId);
        return list.stream().map(a -> toVO(a, user, null)).toList();
    }

    @Override
    public PageResult<AppealVO> adminPage(String status, Integer page, Integer size) {
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 ? 10 : Math.min(size, 50);
        LambdaQueryWrapper<Appeal> qw = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(status)) {
            qw.eq(Appeal::getStatus, status);
        }
        qw.orderByDesc(Appeal::getCreateTime);
        IPage<Appeal> pg = appealMapper.selectPage(new Page<>(p, s), qw);
        List<Appeal> records = pg.getRecords();
        if (records.isEmpty()) {
            return PageResult.of(List.of(), pg.getTotal(), p, s);
        }
        // 批量补全用户 + 处理人信息
        Set<Long> userIds = records.stream().map(Appeal::getUserId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> handlerIds = records.stream().map(Appeal::getHandlerId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> allIds = new java.util.HashSet<>(userIds);
        allIds.addAll(handlerIds);
        Map<Long, User> userMap = allIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(allIds).stream().collect(Collectors.toMap(User::getId, u -> u));
        List<AppealVO> voList = records.stream()
                .map(a -> toVO(a, userMap.get(a.getUserId()), userMap.get(a.getHandlerId())))
                .toList();
        return PageResult.of(voList, pg.getTotal(), p, s);
    }

    @Override
    public long pendingCount() {
        Long c = appealMapper.selectCount(new LambdaQueryWrapper<Appeal>().eq(Appeal::getStatus, "PENDING"));
        return c == null ? 0 : c;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AppealVO handle(Long appealId, Long handlerId, AppealHandleRequest request) {
        Appeal appeal = appealMapper.selectById(appealId);
        if (appeal == null) {
            throw BizException.of(ErrorCode.APPEAL_NOT_FOUND);
        }
        if (!"PENDING".equals(appeal.getStatus())) {
            throw BizException.of(ErrorCode.APPEAL_ALREADY_HANDLED);
        }
        User target = userMapper.selectById(appeal.getUserId());
        if (target == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }

        boolean approve = Boolean.TRUE.equals(request.getApprove());
        LocalDateTime now = LocalDateTime.now();
        Appeal update = new Appeal();
        update.setId(appealId);
        update.setHandlerId(handlerId);
        update.setHandleTime(now);

        if (approve) {
            update.setStatus("APPROVED");
            // 解封用户
            User userUpdate = new User();
            userUpdate.setId(target.getId());
            userUpdate.setStatus(CommonConstants.STATUS_NORMAL);
            userUpdate.setBanEndTime(null);
            userMapper.updateById(userUpdate);
            // 清理 Redis 封禁缓存
            redisTemplate.opsForZSet().remove(RedisKeys.BANNED_USERS, String.valueOf(target.getId()));
            redisTemplate.delete(RedisKeys.banInfo(target.getId()));
        } else {
            update.setStatus("REJECTED");
            String rejectReason = request.getRejectReason() == null ? "" : request.getRejectReason().trim();
            if (rejectReason.length() > 200) {
                throw new BizException("驳回理由不能超过 200 字");
            }
            update.setRejectReason(rejectReason);
            // 驳回：保持封禁状态不变
        }
        appealMapper.updateById(update);

        appeal.setStatus(update.getStatus());
        appeal.setHandlerId(handlerId);
        appeal.setHandleTime(now);
        appeal.setRejectReason(update.getRejectReason());

        // 通知申诉用户结果（category=system，进入用户消息列表）
        NotificationInternalRequest n = new NotificationInternalRequest();
        n.setReceiverIds(List.of(target.getId()));
        n.setReceiverRole(CommonConstants.ROLE_USER);
        n.setType(TYPE_APPEAL);
        n.setCategory(CATEGORY_SYSTEM);
        n.setBizId(appealId);
        if (approve) {
            n.setTitle("申诉已通过");
            n.setContent("您的账号已解除封禁，请遵守社区规范。");
        } else {
            n.setTitle("申诉已驳回");
            String r = StringUtils.hasText(appeal.getRejectReason()) ? appeal.getRejectReason() : "未通过审核";
            n.setContent("您的申诉未通过审核。理由：" + r);
        }
        notificationGateway.createBatch(n);

        // 清掉对应管理员待办（标记 admin_appeal + 申诉ID 的通知为已读）
        notificationGateway.readByBiz(TYPE_ADMIN_APPEAL, appealId);

        User handler = userMapper.selectById(handlerId);
        return toVO(appeal, target, handler);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void ban(Long userId, BanRequest request) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        // SRS ADM-03：管理员账号不可被其他管理员冻结
        if (CommonConstants.ROLE_ADMIN.equals(user.getRole())) {
            throw new BizException("不能封禁管理员账号");
        }
        boolean permanent = request.getDays() == null || request.getDays() <= 0;
        LocalDateTime banEnd = null;
        int days = 0;
        if (!permanent) {
            days = request.getDays();
            banEnd = LocalDateTime.now().plusDays(days);
        }
        User update = new User();
        update.setId(userId);
        update.setStatus(permanent ? CommonConstants.STATUS_PERMANENT_BANNED : CommonConstants.STATUS_BANNED);
        update.setBanEndTime(banEnd);
        if (user.getWarningCount() == null) {
            update.setWarningCount(1);
        } else {
            update.setWarningCount(user.getWarningCount() + 1);
        }
        userMapper.updateById(update);

        // 写入 Redis 封禁缓存：ZSET score = 解封时间戳（永久封禁 = 远期哨兵值），
        // 网关按「score 是否已过当前时间」判断，临时封禁到期后不需要任何定时任务自动生效
        long banScore = permanent
                ? RedisKeys.PERMANENT_BAN_SCORE
                : banEnd.atZone(java.time.ZoneId.systemDefault()).toEpochSecond();
        redisTemplate.opsForZSet().add(RedisKeys.BANNED_USERS, String.valueOf(userId), banScore);
        Map<String, String> banInfo = new LinkedHashMap<>();
        banInfo.put("reason", request.getReason() == null ? "" : request.getReason().trim());
        banInfo.put("days", String.valueOf(days));
        banInfo.put("banTime", LocalDateTime.now().toString());
        if (banEnd != null) {
            banInfo.put("expireTime", banEnd.toString());
        }
        redisTemplate.opsForHash().putAll(RedisKeys.banInfo(userId), banInfo);
        // 普通封禁：到期后自动失效，详情随 banEndTime 过期；永久封禁不过期
        if (!permanent && banEnd != null) {
            long ttlSec = java.time.Duration.between(LocalDateTime.now(), banEnd).getSeconds();
            if (ttlSec > 0) {
                redisTemplate.expire(RedisKeys.banInfo(userId), ttlSec, TimeUnit.SECONDS);
            }
        }
        recordBan(userId, "BAN", days,
                request.getReason() == null ? null : request.getReason().trim());
        log.info("[封禁] 管理员 {} 封禁用户 {}（{}），原因：{}", UserContext.getUserId(), userId,
                permanent ? "永久" : days + " 天", request.getReason());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void unban(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        boolean banned = CommonConstants.STATUS_BANNED.equals(user.getStatus())
                || CommonConstants.STATUS_PERMANENT_BANNED.equals(user.getStatus());
        if (!banned) {
            throw BizException.of(ErrorCode.APPEAL_TARGET_NOT_BANNED);
        }
        User update = new User();
        update.setId(userId);
        update.setStatus(CommonConstants.STATUS_NORMAL);
        update.setBanEndTime(null);
        userMapper.updateById(update);
        redisTemplate.opsForZSet().remove(RedisKeys.BANNED_USERS, String.valueOf(userId));
        redisTemplate.delete(RedisKeys.banInfo(userId));
        recordBan(userId, "UNBAN", 0, "手动解封");
    }

    @Override
    public List<UserBanRecord> banRecords(Long userId) {
        if (userId == null) {
            return List.of();
        }
        return banRecordMapper.selectList(new LambdaQueryWrapper<UserBanRecord>()
                .eq(UserBanRecord::getUserId, userId)
                .orderByDesc(UserBanRecord::getId)
                .last("limit 50"));
    }

    /** 写入冻结 / 解冻记录（SRS ADM-03） */
    private void recordBan(Long userId, String action, int days, String reason) {
        try {
            UserBanRecord record = new UserBanRecord();
            record.setUserId(userId);
            record.setAdminId(UserContext.getUserId());
            record.setAction(action);
            record.setDays(days);
            record.setReason(reason == null ? null : (reason.length() > 200 ? reason.substring(0, 200) : reason));
            banRecordMapper.insert(record);
        } catch (Exception e) {
            // 记录失败不影响封禁主流程
            log.warn("[封禁记录] 写入失败 userId={} action={}：{}", userId, action, e.getMessage());
        }
    }

    /** 管理员ID列表（带 5 分钟缓存） */
    private List<Long> getAdminIds() {
        Set<String> cached = redisTemplate.opsForSet().members(RedisKeys.ADMIN_IDS);
        if (cached != null && !cached.isEmpty()) {
            return cached.stream().map(s -> {
                try {
                    return Long.parseLong(s);
                } catch (NumberFormatException e) {
                    return null;
                }
            }).filter(java.util.Objects::nonNull).toList();
        }
        List<User> admins = userMapper.selectList(new LambdaQueryWrapper<User>()
                .eq(User::getRole, CommonConstants.ROLE_ADMIN));
        if (admins.isEmpty()) {
            return List.of();
        }
        List<Long> ids = admins.stream().map(User::getId).toList();
        String[] idStrs = ids.stream().map(String::valueOf).toArray(String[]::new);
        redisTemplate.opsForSet().add(RedisKeys.ADMIN_IDS, idStrs);
        redisTemplate.expire(RedisKeys.ADMIN_IDS, ADMIN_IDS_TTL_MIN, TimeUnit.MINUTES);
        return ids;
    }

    private AppealVO toVO(Appeal appeal, User user, User handler) {
        AppealVO vo = new AppealVO();
        vo.setId(appeal.getId());
        vo.setUserId(appeal.getUserId());
        vo.setBanReason(appeal.getBanReason());
        vo.setReason(appeal.getReason());
        vo.setEvidenceUrls(fromEvidenceJson(appeal.getEvidenceUrls()));
        vo.setStatus(appeal.getStatus());
        vo.setRejectReason(appeal.getRejectReason());
        vo.setHandlerId(appeal.getHandlerId());
        vo.setHandleTime(appeal.getHandleTime());
        vo.setCreateTime(appeal.getCreateTime());
        if (user != null) {
            vo.setUsername(user.getUsername());
            vo.setNickname(user.getNickname());
            vo.setAvatarUrl(user.getAvatarUrl());
        }
        if (handler != null) {
            vo.setHandlerName(StringUtils.hasText(handler.getNickname()) ? handler.getNickname() : handler.getUsername());
        }
        return vo;
    }

    private String toEvidenceJson(List<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(urls);
        } catch (JsonProcessingException e) {
            log.warn("[申诉凭证序列化失败]", e);
            return null;
        }
    }

    private List<String> fromEvidenceJson(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException e) {
            log.warn("[申诉凭证反序列化失败] {}", json);
            return List.of();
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
}
