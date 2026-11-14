package com.fantasy.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.dto.VipOrderCreateRequest;
import com.fantasy.user.dto.VipOrderVO;
import com.fantasy.user.dto.VipPayResultVO;
import com.fantasy.user.dto.VipPlanVO;
import com.fantasy.user.dto.VipStatusVO;
import com.fantasy.user.entity.User;
import com.fantasy.user.entity.VipPlan;
import com.fantasy.user.entity.VipShare;
import com.fantasy.user.entity.VipOrder;
import com.fantasy.user.config.PayProperties;
import com.fantasy.user.mapper.UserMapper;
import com.fantasy.user.mapper.VipOrderMapper;
import com.fantasy.user.pay.AlipayPayService;
import com.fantasy.user.service.VipService;
import com.fantasy.user.service.WalletService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * VIP 会员与模拟支付服务实现。
 * <p>套餐为服务端静态常量；支付为课程演示用模拟通道（payMethod=MOCK），不产生真实扣费。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VipServiceImpl implements VipService {

    /** VIP 类型：未开通 / 注册体验 / 普通会员 / 超级会员 */
    private static final String VIP_TYPE_NORMAL = "NORMAL";
    private static final String VIP_TYPE_VIP = "VIP";
    private static final String VIP_TYPE_SVIP = "SVIP";
    private static final String TIER_VIP = "VIP";
    private static final String TIER_SVIP = "SVIP";

    /** 内测账号角色 */
    private static final String ROLE_TESTER = "TESTER";

    /** 订单状态 */
    private static final String ORDER_STATUS_PENDING = "PENDING";
    private static final String ORDER_STATUS_PAID = "PAID";
    private static final String ORDER_STATUS_CANCELLED = "CANCELLED";

    /** 模拟支付方式 */
    private static final String PAY_METHOD_MOCK = "MOCK";
    /** 支付宝沙箱 */
    private static final String PAY_METHOD_ALIPAY = "ALIPAY";
    /** 微信支付（APIv3 Native，需要商户号） */
    private static final String PAY_METHOD_WXPAY = "WXPAY";
    /** 星币（平台代币，1 元 = 100 星币） */
    private static final String PAY_METHOD_COIN = "COIN";
    /** 支付通道不可用 */
    private static final int CODE_PAY_CHANNEL_UNAVAILABLE = 4007;

    /** 订单号前缀与时间格式（VIP + 17 位时间 + 4 位随机数，共 24 位） */
    private static final String ORDER_NO_PREFIX = "VIP";
    private static final DateTimeFormatter ORDER_NO_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");

    /** 最近订单默认 / 最大条数 */
    private static final int DEFAULT_ORDER_LIMIT = 5;
    private static final int MAX_ORDER_LIMIT = 20;

    /** 内测免费续费天数范围 1..3650 */
    private static final int MIN_TEST_RENEW_DAYS = 1;
    private static final int MAX_TEST_RENEW_DAYS = 3650;

    private static final long SECONDS_PER_DAY = 86400L;

    /** 划线价系数：originPrice = price * 1.25 */
    private static final BigDecimal ORIGIN_PRICE_FACTOR = new BigDecimal("1.25");

    /** VIP 业务异常码（未改动 fantasy-common 的 ErrorCode，4001-4010 为 VIP 模块自定义段位） */
    private static final int CODE_PLAN_NOT_FOUND = 4001;
    private static final int CODE_ORDER_NOT_FOUND = 4002;
    private static final int CODE_ORDER_NOT_OWNER = 4003;
    private static final int CODE_ORDER_ALREADY_PAID = 4004;
    private static final int CODE_ORDER_STATUS_INVALID = 4005;
    private static final int CODE_RENEW_DAYS_INVALID = 4006;
    /** 超级会员生效期间不允许购买普通会员，避免把 SVIP 剩余天数降级消耗 */
    private static final int CODE_TIER_DOWNGRADE = 4009;
    /** 仅内测账号可用（spec 明确要求 403） */
    private static final int CODE_TESTER_ONLY = 403;

    /** VIP 套餐（服务端静态常量，与 spec 1.1 表格一致） */
    private static final List<PlanDef> PLANS = List.of(
            // 普通 VIP
            new PlanDef(101L, "7 天体验卡", 7, new BigDecimal("6.00"), "尝鲜", false,
                    "7 天会员曲库 + 金色头像挂件，先尝一口会员的甜", TIER_VIP, 0),
            new PlanDef(102L, "30 天月卡", 30, new BigDecimal("18.00"), "热门", true,
                    "30 天会员曲库、金色头像挂件与 30 天离线下载", TIER_VIP, 1),
            new PlanDef(103L, "90 天季卡", 90, new BigDecimal("45.00"), "超值", false,
                    "90 天普通会员权益，比月卡更划算", TIER_VIP, 3),
            new PlanDef(104L, "365 天年卡", 365, new BigDecimal("168.00"), "最划算", false,
                    "365 天普通会员权益，并享专属客服", TIER_VIP, 12),
            // 超级 SVIP
            new PlanDef(201L, "7 天体验卡", 7, new BigDecimal("12.00"), "尝鲜", false,
                    "7 天超级会员曲库 + 极光幻境头像挂件", TIER_SVIP, 0),
            new PlanDef(202L, "30 天月卡", 30, new BigDecimal("30.00"), "热门", true,
                    "30 天超级会员曲库、极光挂件与 90 天离线下载", TIER_SVIP, 1),
            new PlanDef(203L, "90 天季卡", 90, new BigDecimal("78.00"), "超值", false,
                    "90 天超级会员全部权益，比月卡更划算", TIER_SVIP, 3),
            new PlanDef(204L, "365 天年卡", 365, new BigDecimal("258.00"), "最划算", false,
                    "365 天超级会员全部权益，并享最高优先级客服", TIER_SVIP, 12));

    private final UserMapper userMapper;
    private final VipOrderMapper vipOrderMapper;
    private final AlipayPayService alipayPayService;
    private final PayProperties payProperties;
    private final WalletService walletService;
    private final com.fantasy.user.mapper.VipPlanMapper vipPlanMapper;
    private final com.fantasy.user.service.VipShareService vipShareService;

    /** 在售套餐（读库；库里没数据时回落到内置常量，保证老库也能跑） */
    private List<VipPlan> enabledPlans() {
        List<VipPlan> rows = vipPlanMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<VipPlan>()
                        .eq(VipPlan::getEnabled, 1)
                        .orderByAsc(VipPlan::getSort));
        if (!rows.isEmpty()) {
            return rows;
        }
        return PLANS.stream().map(plan -> {
            VipPlan row = new VipPlan();
            row.setId(plan.id());
            row.setName(plan.name());
            row.setTier(plan.tier());
            row.setDays(plan.days());
            row.setMonths(plan.months());
            row.setPrice(plan.price());
            row.setBadge(plan.badge());
            row.setRecommended(plan.recommended() ? 1 : 0);
            row.setEnabled(1);
            row.setSort(0);
            row.setDescription(plan.desc());
            return row;
        }).toList();
    }

    @Override
    public List<VipPlanVO> listPlans() {
        return enabledPlans().stream().map(plan -> {
            VipPlanVO vo = new VipPlanVO();
            vo.setId(plan.getId());
            vo.setName(plan.getName());
            vo.setDays(plan.getDays());
            vo.setMonths(plan.getMonths() == null ? 0 : plan.getMonths());
            vo.setPrice(plan.getPrice());
            // 划线价 = 现价 * 1.25，按分四舍五入
            vo.setOriginPrice(plan.getPrice().multiply(ORIGIN_PRICE_FACTOR).setScale(2, RoundingMode.HALF_UP));
            vo.setBadge(plan.getBadge());
            vo.setRecommended(plan.getRecommended() != null && plan.getRecommended() == 1);
            vo.setDesc(plan.getDescription());
            vo.setTier(plan.getTier());
            vo.setTierName(TIER_SVIP.equals(plan.getTier()) ? "超级会员" : "普通会员");
            return vo;
        }).toList();
    }

    @Override
    public VipStatusVO status(Long userId) {
        return toStatusVO(requireUser(userId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public VipOrderVO createOrder(Long userId, VipOrderCreateRequest request) {
        PlanDef plan = findPlan(request.getPlanId());
        if (plan == null) {
            throw new BizException(CODE_PLAN_NOT_FOUND, "套餐不存在，请刷新页面后重试");
        }
        User current = requireUser(userId);
        if (isActiveSvip(current) && TIER_VIP.equals(plan.tier())) {
            throw new BizException(CODE_TIER_DOWNGRADE,
                    "超级会员生效中，暂不支持购买普通会员；到期后会自动恢复普通会员购买");
        }
        VipOrder order = new VipOrder();
        order.setOrderNo(generateOrderNo());
        order.setUserId(userId);
        order.setPlanId(plan.id());
        order.setPlanName(plan.name());
        order.setTier(plan.tier());
        order.setDays(plan.days());
        order.setPrice(plan.price());
        order.setStatus(ORDER_STATUS_PENDING);
        vipOrderMapper.insert(order);
        log.info("[VIP 订单创建] userId={} orderNo={} tier={} planId={} days={} price={}",
                userId, order.getOrderNo(), plan.tier(), plan.id(), plan.days(), plan.price());
        return toOrderVO(order);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public VipPayResultVO payOrder(Long userId, Long orderId, String method) {
        // 会员只能通过星币购买：人民币侧（支付宝/微信）只用于充值星币，不再直接付会员
        String channel = normalizePayMethod(method);
        if (!PAY_METHOD_COIN.equals(channel)) {
            throw new BizException(CODE_PAY_CHANNEL_UNAVAILABLE,
                    "会员仅支持星币支付，请先在「个人中心 - 星币钱包」充值星币");
        }
        return payWithCoins(userId, orderId);
    }

    /** 支付宝：生成跳转链接，订单保持 PENDING，等异步回调确认后再改状态 */
    private VipPayResultVO startAlipayPay(Long userId, Long orderId) {
        requireUser(userId);
        VipOrder order = vipOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(CODE_ORDER_NOT_FOUND, "订单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new BizException(CODE_ORDER_NOT_OWNER, "无权操作该订单");
        }
        if (ORDER_STATUS_PAID.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_ALREADY_PAID, "订单已支付，请勿重复支付");
        }
        if (!ORDER_STATUS_PENDING.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_STATUS_INVALID, "订单已取消或状态异常，无法支付");
        }
        String subject = "幻乐 VIP · " + order.getPlanName();
        String payUrl = alipayPayService.buildPayUrl(order.getOrderNo(), order.getPrice(), subject);
        // 优先走当面付拿真二维码；沙箱没签约时退化用收银台链接画二维码（手机扫码也能打开收银台）
        String qrCode = alipayPayService.precreate(order.getOrderNo(), order.getPrice(), subject);
        boolean nativeQr = qrCode != null;
        if (!nativeQr) {
            qrCode = payUrl;
        }
        log.info("[VIP 支付宝下单] userId={} orderNo={} amount={} qrCodeMode={}",
                userId, order.getOrderNo(), order.getPrice(), nativeQr ? "NATIVE" : "PAGE_URL");

        VipPayResultVO result = new VipPayResultVO();
        result.setOrderId(order.getId());
        result.setOrderNo(order.getOrderNo());
        result.setStatus(ORDER_STATUS_PENDING);
        result.setPayMethod(PAY_METHOD_ALIPAY);
        result.setPayUrl(payUrl);
        result.setQrCode(qrCode);
        result.setQrMode(nativeQr ? "NATIVE" : "PAGE_URL");
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean markPaidByAlipay(String orderNo, String tradeNo, BigDecimal amount) {
        if (!StringUtils.hasText(orderNo) || amount == null) {
            return false;
        }
        VipOrder order = vipOrderMapper.selectOne(new LambdaQueryWrapper<VipOrder>()
                .eq(VipOrder::getOrderNo, orderNo));
        if (order == null) {
            log.warn("[支付宝回调] 找不到订单 orderNo={}", orderNo);
            return false;
        }
        // 幂等：支付宝会重复回调，已支付直接回 success
        if (ORDER_STATUS_PAID.equals(order.getStatus())) {
            return true;
        }
        if (!ORDER_STATUS_PENDING.equals(order.getStatus())) {
            log.warn("[支付宝回调] 订单状态异常 orderNo={} status={}", orderNo, order.getStatus());
            return false;
        }
        if (order.getPrice() == null || order.getPrice().compareTo(amount) != 0) {
            log.warn("[支付宝回调] 金额不匹配 orderNo={} 订单={} 实付={}", orderNo, order.getPrice(), amount);
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        int updated = vipOrderMapper.update(null, new LambdaUpdateWrapper<VipOrder>()
                .eq(VipOrder::getId, order.getId())
                .eq(VipOrder::getStatus, ORDER_STATUS_PENDING)
                .set(VipOrder::getStatus, ORDER_STATUS_PAID)
                .set(VipOrder::getPayMethod, PAY_METHOD_ALIPAY)
                .set(VipOrder::getTradeNo, tradeNo)
                .set(VipOrder::getPayTime, now));
        if (updated == 0) {
            // 并发回来两次回调，另一条已经置为已支付
            return true;
        }
        if (userMapper.extendVip(order.getUserId(), order.getDays(), tierOf(order)) == 0) {
            log.error("[支付宝回调] 延长 VIP 失败 orderNo={} userId={}", orderNo, order.getUserId());
            return false;
        }
        log.info("[VIP 支付宝支付成功] userId={} orderNo={} tradeNo={} days={}",
                order.getUserId(), orderNo, tradeNo, order.getDays());
        return true;
    }

    /** 支付方式归一化：未知值一律按 MOCK 处理（会员现在只接受 COIN，其余会被拒绝） */
    private static String normalizePayMethod(String method) {
        if (!StringUtils.hasText(method)) {
            return PAY_METHOD_MOCK;
        }
        String value = method.trim().toUpperCase();
        if (PAY_METHOD_ALIPAY.equals(value) || PAY_METHOD_WXPAY.equals(value) || PAY_METHOD_COIN.equals(value)) {
            return value;
        }
        return PAY_METHOD_MOCK;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public VipOrderVO cancelOrder(Long userId, Long orderId) {
        requireUser(userId);
        VipOrder order = vipOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(CODE_ORDER_NOT_FOUND, "订单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new BizException(CODE_ORDER_NOT_OWNER, "无权操作该订单");
        }
        if (ORDER_STATUS_PAID.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_ALREADY_PAID, "订单已支付，无法取消");
        }
        if (!ORDER_STATUS_PENDING.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_STATUS_INVALID, "订单已取消或状态异常");
        }
        int updated = vipOrderMapper.update(null, new LambdaUpdateWrapper<VipOrder>()
                .eq(VipOrder::getId, order.getId())
                .eq(VipOrder::getStatus, ORDER_STATUS_PENDING)
                .set(VipOrder::getStatus, ORDER_STATUS_CANCELLED));
        if (updated == 0) {
            throw new BizException(CODE_ORDER_STATUS_INVALID, "订单状态已变化，请刷新后重试");
        }
        log.info("[VIP 订单取消] userId={} orderNo={}", userId, order.getOrderNo());
        order.setStatus(ORDER_STATUS_CANCELLED);
        return toOrderVO(order);
    }
    /** 用星币支付 VIP 订单：扣币 + 置已支付 + 延长会员，全部在一个事务里（币数 = 金额 × 100） */
    @Transactional(rollbackFor = Exception.class)
    public VipPayResultVO payWithCoins(Long userId, Long orderId) {
        User current = requireUser(userId);
        VipOrder order = vipOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(CODE_ORDER_NOT_FOUND, "订单不存在");
        }
        if (!userId.equals(order.getUserId())) {
            throw new BizException(CODE_ORDER_NOT_OWNER, "无权操作该订单");
        }
        if (ORDER_STATUS_PAID.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_ALREADY_PAID, "订单已支付，请勿重复支付");
        }
        if (!ORDER_STATUS_PENDING.equals(order.getStatus())) {
            throw new BizException(CODE_ORDER_STATUS_INVALID, "订单已取消或状态异常，无法支付");
        }
        if (isActiveSvip(current) && TIER_VIP.equals(order.getTier())) {
            throw new BizException(CODE_TIER_DOWNGRADE,
                    "超级会员生效中，暂不支持购买普通会员；到期后会自动恢复普通会员购买");
        }
        long coins = order.getPrice() == null ? 0L
                : order.getPrice().multiply(BigDecimal.valueOf(WalletService.COINS_PER_YUAN)).longValue();
        if (!walletService.spend(userId, coins, order.getOrderNo(), "购买 " + order.getPlanName())) {
            throw new BizException(4008, "星币余额不足，请先到「个人中心 - 星币钱包」充值");
        }
        LocalDateTime now = LocalDateTime.now();
        int updated = vipOrderMapper.update(null, new LambdaUpdateWrapper<VipOrder>()
                .eq(VipOrder::getId, order.getId())
                .eq(VipOrder::getStatus, ORDER_STATUS_PENDING)
                .set(VipOrder::getStatus, ORDER_STATUS_PAID)
                .set(VipOrder::getPayMethod, PAY_METHOD_COIN)
                .set(VipOrder::getPayTime, now));
        if (updated == 0) {
            throw new BizException(CODE_ORDER_ALREADY_PAID, "订单已支付，请勿重复支付");
        }
        userMapper.extendVip(userId, order.getDays(), tierOf(order));
        User latest = requireUser(userId);
        log.info("[VIP 星币支付成功] userId={} orderNo={} coins={} tier={} days={}",
                userId, order.getOrderNo(), coins, tierOf(order), order.getDays());

        VipPayResultVO result = new VipPayResultVO();
        result.setOrderId(order.getId());
        result.setOrderNo(order.getOrderNo());
        result.setStatus(ORDER_STATUS_PAID);
        result.setPayMethod(PAY_METHOD_COIN);
        result.setPayTime(now);
        result.setVip(toStatusVO(latest));
        return result;
    }
    @Override
    public List<VipOrderVO> recentOrders(Long userId, Integer limit) {
        int size = (limit == null || limit < 1) ? DEFAULT_ORDER_LIMIT : Math.min(limit, MAX_ORDER_LIMIT);
        List<VipOrder> orders = vipOrderMapper.selectList(new LambdaQueryWrapper<VipOrder>()
                .eq(VipOrder::getUserId, userId)
                .orderByDesc(VipOrder::getCreateTime)
                .orderByDesc(VipOrder::getId)
                .last("limit " + size));
        return orders.stream().map(this::toOrderVO).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public VipStatusVO testerRenew(Long userId, Integer days) {
        requireTester(userId, "仅内测账号可使用 VIP 续费测试功能");
        if (days == null || days < MIN_TEST_RENEW_DAYS || days > MAX_TEST_RENEW_DAYS) {
            throw new BizException(CODE_RENEW_DAYS_INVALID, "续费天数需在 1-3650 之间");
        }
        if (userMapper.extendVip(userId, days, TIER_VIP) == 0) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        User latest = requireUser(userId);
        log.info("[内测 VIP 免费续费] userId={} days={} vipExpireTime={}", userId, days, latest.getVipExpireTime());
        return toStatusVO(latest);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public VipStatusVO testerExpire(Long userId) {
        User user = requireTester(userId, "仅内测账号可使用 VIP 过期测试功能");
        // 模拟过期：到期时间置为 1 分钟前，便于前端验证过期提示与续费流程
        LocalDateTime newExpireTime = LocalDateTime.now().minusMinutes(1);
        updateVip(userId, newExpireTime);
        user.setVipType(VIP_TYPE_VIP);
        user.setVipExpireTime(newExpireTime);
        log.info("[内测 VIP 模拟过期] userId={} vipExpireTime={}", userId, newExpireTime);
        return toStatusVO(user);
    }

    // ---------------------------------------------------------------- 私有方法

    /** 查用户，不存在抛业务异常 */
    private User requireUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.USER_NOT_FOUND);
        }
        return user;
    }

    /** 内测接口守卫：非 TESTER 一律 403 */
    private User requireTester(Long userId, String message) {
        User user = requireUser(userId);
        if (!isTester(user)) {
            throw new BizException(CODE_TESTER_ONLY, message);
        }
        return user;
    }

    /**
     * 是否内测账号：网关透传的 JWT 角色或数据库角色任一为 TESTER 即可。
     * <p>直接改 t_user.role 为 TESTER 的演示账号无需重新登录也能使用内测功能。</p>
     */
    private boolean isTester(User user) {
        return ROLE_TESTER.equalsIgnoreCase(UserContext.getRole())
                || ROLE_TESTER.equalsIgnoreCase(user.getRole());
    }

    /** 当前是否处于超级会员生效期 */
    private boolean isActiveSvip(User user) {
        return user != null
                && VIP_TYPE_SVIP.equalsIgnoreCase(user.getVipType())
                && user.getVipExpireTime() != null
                && user.getVipExpireTime().isAfter(LocalDateTime.now());
    }

    /** 更新用户会员信息 */
    private void updateVip(Long userId, LocalDateTime expireTime) {
        User update = new User();
        update.setId(userId);
        update.setVipType(VIP_TYPE_VIP);
        update.setVipExpireTime(expireTime);
        userMapper.updateById(update);
    }

    /** 新的到期时间 = max(now, 原有效期（原会员且未过期时）) + days */
    /** 组装 VIP 状态：active / expired / 剩余或过期天数 / 展示文案 */
    private VipStatusVO toStatusVO(User user) {
        String vipType = StringUtils.hasText(user.getVipType()) ? user.getVipType() : VIP_TYPE_NORMAL;
        int level = levelOf(vipType);
        LocalDateTime expireTime = user.getVipExpireTime();
        LocalDateTime now = LocalDateTime.now();
        boolean notNormal = !VIP_TYPE_NORMAL.equals(vipType);
        boolean active = notNormal && expireTime != null && expireTime.isAfter(now);
        boolean expired = notNormal && (expireTime == null || !expireTime.isAfter(now));
        int remainingDays = active ? ceilDays(Duration.between(now, expireTime).getSeconds()) : 0;
        int expiredDays = expired
                ? (expireTime == null ? 1 : ceilDays(Duration.between(expireTime, now).getSeconds()))
                : 0;

        // SRS VIP-02 亲密关系共享：自己没有生效会员时，检查是否接受了别人的共享
        VipShare shared = null;
        if (!active) {
            shared = vipShareService.activeShareOf(user.getId());
            if (shared != null) {
                User owner = userMapper.selectById(shared.getOwnerId());
                boolean ownerActive = owner != null && owner.getVipExpireTime() != null
                        && owner.getVipExpireTime().isAfter(now)
                        && owner.getVipType() != null && !VIP_TYPE_NORMAL.equalsIgnoreCase(owner.getVipType());
                if (ownerActive) {
                    vipType = owner.getVipType();
                    level = levelOf(vipType);
                    expireTime = owner.getVipExpireTime();
                    active = true;
                    expired = false;
                    remainingDays = ceilDays(Duration.between(now, expireTime).getSeconds());
                    expiredDays = 0;
                } else {
                    shared = null;
                }
            }
        }

        VipStatusVO vo = new VipStatusVO();
        vo.setVipType(vipType);
        vo.setLevel(level);
        vo.setShared(shared != null);
        vo.setTierName(tierNameOf(vipType));
        vo.setVipExpireTime(expireTime);
        vo.setActive(active);
        vo.setExpired(expired);
        vo.setRemainingDays(remainingDays);
        vo.setExpiredDays(expiredDays);
        vo.setRemainingText(buildRemainingText(vipType, expireTime, active, remainingDays, expiredDays));
        vo.setIsTester(isTester(user));
        vo.setUsername(user.getUsername());
        vo.setNickname(user.getNickname());
        return vo;
    }

    /** 会员类型 → 权益等级：SVIP=2；VIP/EXPERIENCE=1；其它=0 */
    private int levelOf(String vipType) {
        if (VIP_TYPE_SVIP.equalsIgnoreCase(vipType)) {
            return 2;
        }
        if (VIP_TYPE_VIP.equalsIgnoreCase(vipType) || "EXPERIENCE".equalsIgnoreCase(vipType)) {
            return 1;
        }
        return 0;
    }

    /** 会员类型 → 展示名称 */
    private String tierNameOf(String vipType) {
        if (VIP_TYPE_SVIP.equalsIgnoreCase(vipType)) {
            return "超级会员";
        }
        if ("EXPERIENCE".equalsIgnoreCase(vipType)) {
            return "体验会员";
        }
        if (VIP_TYPE_VIP.equalsIgnoreCase(vipType)) {
            return "普通会员";
        }
        return "未开通";
    }

    /** 剩余 / 过期天数统一向上取整，且至少 1（刚开通、刚过期也显示 1 天） */
    private int ceilDays(long seconds) {
        long safeSeconds = Math.max(seconds, 0L);
        long days = (safeSeconds + SECONDS_PER_DAY - 1) / SECONDS_PER_DAY;
        return (int) Math.max(days, 1L);
    }

    private String buildRemainingText(String vipType, LocalDateTime expireTime,
                                      boolean active, int remainingDays, int expiredDays) {
        if (VIP_TYPE_NORMAL.equals(vipType)) {
            return "未开通";
        }
        if (expireTime == null) {
            // 历史脏数据兜底：vipType 非 NORMAL 但没有到期时间，按永久开通展示
            return "已永久开通";
        }
        if (active) {
            return "剩余 " + remainingDays + " 天";
        }
        return "已过期 " + expiredDays + " 天";
    }

    private PlanDef findPlan(Long planId) {
        if (planId == null) {
            return null;
        }
        // 只允许购买在售套餐（下架套餐不可购买）
        return enabledPlans().stream()
                .filter(plan -> plan.getId().equals(planId))
                .findFirst()
                .map(plan -> new PlanDef(plan.getId(), plan.getName(), plan.getDays(),
                        plan.getPrice(), plan.getBadge(),
                        plan.getRecommended() != null && plan.getRecommended() == 1,
                        plan.getDescription(), plan.getTier(),
                        plan.getMonths() == null ? 0 : plan.getMonths()))
                .orElse(null);
    }

    /** 订单号：VIP + yyyyMMddHHmmssSSS + 4 位随机数（24 位，小于字段长度 40） */
    private String generateOrderNo() {
        return ORDER_NO_PREFIX + LocalDateTime.now().format(ORDER_NO_TIME_FORMATTER)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    private VipOrderVO toOrderVO(VipOrder order) {
        VipOrderVO vo = new VipOrderVO();
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setPlanId(order.getPlanId());
        vo.setPlanName(order.getPlanName());
        vo.setTier(tierOf(order));
        vo.setDays(order.getDays());
        vo.setPrice(order.getPrice());
        vo.setStatus(order.getStatus());
        vo.setCreateTime(order.getCreateTime());
        return vo;
    }

    /** 老订单没有 tier 时按普通 VIP 处理，保证兼容历史数据 */
    private String tierOf(VipOrder order) {
        return order != null && StringUtils.hasText(order.getTier()) ? order.getTier() : TIER_VIP;
    }

    /** 套餐静态定义 */
    private record PlanDef(Long id, String name, Integer days, BigDecimal price,
                           String badge, Boolean recommended, String desc, String tier, int months) {
    }
}
