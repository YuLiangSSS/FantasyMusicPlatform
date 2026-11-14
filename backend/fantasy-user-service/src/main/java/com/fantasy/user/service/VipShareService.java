package com.fantasy.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.entity.User;
import com.fantasy.user.entity.VipShare;
import com.fantasy.user.mapper.UserMapper;
import com.fantasy.user.mapper.VipShareMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * VIP 亲密关系共享（SRS VIP-02）。
 *
 * <p>VIP / SVIP 用户可以生成邀请码把会员权益共享给好友；好友接受后，
 * 在自己会员过期期间也能享受与邀请人同档的会员权益（在线权益、曲库、下载档位）。
 * 邀请人退出/撤销后共享立即失效。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VipShareService {

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_ACTIVE = "ACTIVE";
    private static final String STATUS_REVOKED = "REVOKED";
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final VipShareMapper shareMapper;
    private final UserMapper userMapper;

    /** 我的共享状态：我发出的 + 我接受的 */
    public Map<String, Object> myShares(Long userId) {
        List<VipShare> mine = shareMapper.selectList(new LambdaQueryWrapper<VipShare>()
                .eq(VipShare::getOwnerId, userId)
                .ne(VipShare::getStatus, STATUS_REVOKED)
                .orderByDesc(VipShare::getId));
        List<VipShare> joined = shareMapper.selectList(new LambdaQueryWrapper<VipShare>()
                .eq(VipShare::getPartnerId, userId)
                .eq(VipShare::getStatus, STATUS_ACTIVE)
                .orderByDesc(VipShare::getId));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("outgoing", mine.stream().map(this::toVO).toList());
        data.put("incoming", joined.stream().map(this::toVO).toList());
        return data;
    }

    /** 生成邀请码（邀请人必须是生效中的会员） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> invite(Long userId) {
        User me = userMapper.selectById(userId);
        boolean activeVip = me != null && me.getVipExpireTime() != null
                && me.getVipExpireTime().isAfter(LocalDateTime.now())
                && me.getVipType() != null && !"NORMAL".equalsIgnoreCase(me.getVipType());
        if (!activeVip) {
            throw new BizException(403, "开通会员后才能把权益共享给好友");
        }
        // 已有待接受的邀请直接复用，避免刷出一堆码
        VipShare pending = shareMapper.selectOne(new LambdaQueryWrapper<VipShare>()
                .eq(VipShare::getOwnerId, userId)
                .eq(VipShare::getStatus, STATUS_PENDING)
                .last("limit 1"));
        if (pending != null) {
            return toVO(pending);
        }
        VipShare share = new VipShare();
        share.setOwnerId(userId);
        share.setCode(randomCode());
        share.setStatus(STATUS_PENDING);
        shareMapper.insert(share);
        log.info("[亲密关系会员] 生成邀请码 userId={} code={}", userId, share.getCode());
        return toVO(share);
    }

    /** 用邀请码接受共享（不能接受自己的、不能重复接受） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> accept(Long userId, String code) {
        if (code == null || code.isBlank()) {
            throw new BizException("请填写邀请码");
        }
        VipShare share = shareMapper.selectOne(new LambdaQueryWrapper<VipShare>()
                .eq(VipShare::getCode, code.trim().toUpperCase())
                .last("limit 1"));
        if (share == null) {
            throw new BizException("邀请码不存在或已失效");
        }
        if (!STATUS_PENDING.equals(share.getStatus())) {
            throw new BizException("这个邀请码已经被使用过了");
        }
        if (userId.equals(share.getOwnerId())) {
            throw new BizException("不能接受自己的邀请");
        }
        // 已经有一份生效中的共享（无论来自谁）就不给重复叠加
        Long active = shareMapper.selectCount(new LambdaQueryWrapper<VipShare>()
                .eq(VipShare::getPartnerId, userId)
                .eq(VipShare::getStatus, STATUS_ACTIVE));
        if (active != null && active > 0) {
            throw new BizException("你已经在享受一份共享会员，不能重复接受");
        }
        share.setPartnerId(userId);
        share.setStatus(STATUS_ACTIVE);
        share.setAcceptTime(LocalDateTime.now());
        shareMapper.updateById(share);
        log.info("[亲密关系会员] 接受共享 owner={} partner={}", share.getOwnerId(), userId);
        return toVO(share);
    }

    /** 邀请人撤销共享 */
    @Transactional(rollbackFor = Exception.class)
    public void revoke(Long userId, Long shareId) {
        VipShare share = shareMapper.selectById(shareId);
        if (share == null || !share.getOwnerId().equals(userId)) {
            throw new BizException(404, "共享记录不存在");
        }
        share.setStatus(STATUS_REVOKED);
        shareMapper.updateById(share);
        log.info("[亲密关系会员] 撤销共享 id={} owner={}", shareId, userId);
    }

    /** 我接受的那份生效中共享（没有则 null） */
    public VipShare activeShareOf(Long userId) {
        if (userId == null) {
            return null;
        }
        return shareMapper.selectOne(new LambdaQueryWrapper<VipShare>()
                .eq(VipShare::getPartnerId, userId)
                .eq(VipShare::getStatus, STATUS_ACTIVE)
                .orderByDesc(VipShare::getId)
                .last("limit 1"));
    }

    private Map<String, Object> toVO(VipShare share) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", share.getId());
        data.put("code", share.getCode());
        data.put("status", share.getStatus());
        data.put("ownerId", share.getOwnerId());
        data.put("partnerId", share.getPartnerId());
        data.put("acceptTime", share.getAcceptTime());
        User owner = userMapper.selectById(share.getOwnerId());
        if (owner != null) {
            data.put("ownerName", owner.getNickname() == null ? owner.getUsername() : owner.getNickname());
        }
        if (share.getPartnerId() != null) {
            User partner = userMapper.selectById(share.getPartnerId());
            if (partner != null) {
                data.put("partnerName", partner.getNickname() == null ? partner.getUsername() : partner.getNickname());
            }
        }
        return data;
    }

    private String randomCode() {
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }
}
