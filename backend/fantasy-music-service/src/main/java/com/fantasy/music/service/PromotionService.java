package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.music.client.UserClient;
import com.fantasy.music.dto.PromotionCreateRequest;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.PromotionApply;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.mapper.MusicSongMapper;
import com.fantasy.music.mapper.PromotionApplyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 推广委托（SRS CRE-06「委托平台进行宣传」）。
 *
 * <p>歌手选一首自己的作品、填写预算（≥500 星币）与投放起止日期提交委托；
 * 提交时用内部接口从钱包扣预算（钱包唯一写入口），管理员审核通过即视为投放，
 * 驳回则把预算原路退回歌手钱包。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PromotionService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final long MIN_BUDGET = 500L;
    /** 同一歌手进行中的推广单上限（PENDING / APPROVED 视为进行中） */
    private static final int MAX_ACTIVE_APPLIES = 3;

    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_APPROVED = "APPROVED";
    private static final String STATUS_REJECTED = "REJECTED";

    private final PromotionApplyMapper promotionMapper;
    private final MusicSongMapper songMapper;
    private final UserClient userClient;

    /** 提交推广委托（扣预算） */
    @Transactional(rollbackFor = Exception.class)
    public PromotionApply create(SingerInfo singer, Long userId, PromotionCreateRequest request) {
        MusicSong song = songMapper.selectById(request.getSongId());
        if (song == null) {
            throw new BizException("推广的歌曲不存在");
        }
        if (!singer.getId().equals(song.getArtistId())) {
            throw new BizException("只能推广自己名下的作品");
        }
        long budget = request.getBudgetCoin() == null ? 0 : request.getBudgetCoin();
        if (budget < MIN_BUDGET) {
            throw new BizException("推广预算至少 " + MIN_BUDGET + " 星币");
        }
        LocalDate startDate = request.getStartDate();
        LocalDate endDate = request.getEndDate();
        if (startDate == null || endDate == null) {
            throw new BizException("请选择投放开始与结束日期");
        }
        if (endDate.isBefore(startDate)) {
            throw new BizException("投放结束日期不能早于开始日期");
        }
        if (startDate.isBefore(LocalDate.now())) {
            throw new BizException("投放开始日期不能早于今天");
        }
        long active = promotionMapper.selectCount(new LambdaQueryWrapper<PromotionApply>()
                .eq(PromotionApply::getSingerId, singer.getId())
                .in(PromotionApply::getStatus, STATUS_PENDING, STATUS_APPROVED));
        if (active >= MAX_ACTIVE_APPLIES) {
            throw new BizException("同时最多 " + MAX_ACTIVE_APPLIES + " 个进行中的推广委托，请等待现有投放结束");
        }

        String tradeNo = "PROMO" + LocalDateTime.now().format(TIME_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
        Map<String, Object> spendBody = new LinkedHashMap<>();
        spendBody.put("userId", userId);
        spendBody.put("coins", budget);
        spendBody.put("bizNo", tradeNo);
        spendBody.put("remark", "推广委托《" + song.getTitle() + "》");
        Result<Map<String, Object>> resp = userClient.spend(spendBody);
        Map<String, Object> data = resp == null ? null : resp.getData();
        if (data == null || !Boolean.TRUE.equals(data.get("paid"))) {
            String message = (resp == null || resp.getMessage() == null) ? "星币余额不足，请先充值" : resp.getMessage();
            throw new BizException(1006, message);
        }

        PromotionApply apply = new PromotionApply();
        apply.setUserId(userId);
        apply.setSingerId(singer.getId());
        apply.setTitle(request.getTitle().trim());
        apply.setSongId(song.getId());
        apply.setSongTitle(song.getTitle());
        apply.setBudgetCoin(budget);
        apply.setStatus(STATUS_PENDING);
        apply.setNote(StringUtils.hasText(request.getNote()) ? request.getNote().trim() : null);
        apply.setTradeNo(tradeNo);
        apply.setStartDate(startDate);
        apply.setEndDate(endDate);
        promotionMapper.insert(apply);
        log.info("[推广委托] 歌手 {} 提交委托 {}（《{}》预算 {}）", singer.getName(), apply.getId(), song.getTitle(), budget);
        return promotionMapper.selectById(apply.getId());
    }

    /** 我的委托 */
    public PageResult<PromotionApply> mine(Long userId, int page, int size) {
        Page<PromotionApply> p = promotionMapper.selectPage(pageParam(page, size),
                new LambdaQueryWrapper<PromotionApply>()
                        .eq(PromotionApply::getUserId, userId)
                        .orderByDesc(PromotionApply::getId));
        return PageResult.of(p.getRecords(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 管理员列表（status 为空查全部） */
    public PageResult<PromotionApply> adminList(String status, int page, int size) {
        LambdaQueryWrapper<PromotionApply> wrapper = new LambdaQueryWrapper<PromotionApply>()
                .eq(StringUtils.hasText(status), PromotionApply::getStatus,
                        StringUtils.hasText(status) ? status.trim().toUpperCase(Locale.ROOT) : null)
                .orderByAsc(PromotionApply::getStatus)
                .orderByDesc(PromotionApply::getId);
        Page<PromotionApply> p = promotionMapper.selectPage(pageParam(page, size), wrapper);
        return PageResult.of(p.getRecords(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 审核：APPROVE 通过（投放）/ REJECT 驳回（退还预算） */
    @Transactional(rollbackFor = Exception.class)
    public PromotionApply handle(Long adminId, Long id, String action, String note) {
        PromotionApply apply = promotionMapper.selectById(id);
        if (apply == null) {
            throw new BizException("推广委托不存在");
        }
        if (!STATUS_PENDING.equals(apply.getStatus())) {
            throw new BizException("该委托已审核");
        }
        String act = StringUtils.hasText(action) ? action.trim().toUpperCase(Locale.ROOT) : "";
        boolean approve = "APPROVE".equals(act) || "APPROVED".equals(act);
        boolean reject = "REJECT".equals(act) || "REJECTED".equals(act);
        if (!approve && !reject) {
            throw new BizException("审核结果只能是通过（APPROVE）或驳回（REJECT）");
        }

        if (reject) {
            // 驳回退还预算：走钱包内部入账接口（同一 tradeNo 便于对账）
            Map<String, Object> earnBody = new LinkedHashMap<>();
            earnBody.put("userId", apply.getUserId());
            earnBody.put("coins", apply.getBudgetCoin());
            earnBody.put("bizNo", apply.getTradeNo() + "-REFUND");
            earnBody.put("remark", "推广委托驳回退款");
            try {
                userClient.earn(earnBody);
            } catch (Exception e) {
                log.error("[推广委托] 退款失败 id={} userId={} coins={}", apply.getId(), apply.getUserId(), apply.getBudgetCoin(), e);
                throw new BizException("退款失败，请稍后重试");
            }
        }

        PromotionApply update = new PromotionApply();
        update.setId(apply.getId());
        update.setStatus(approve ? STATUS_APPROVED : STATUS_REJECTED);
        update.setOperatorId(adminId);
        update.setHandleNote(StringUtils.hasText(note) ? note.trim() : null);
        update.setHandleTime(LocalDateTime.now());
        promotionMapper.updateById(update);
        log.info("[推广委托] 管理员 {} 审核 {} → {}", adminId, apply.getId(), update.getStatus());
        return promotionMapper.selectById(id);
    }

    private Page<PromotionApply> pageParam(int page, int size) {
        return new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 50));
    }
}
