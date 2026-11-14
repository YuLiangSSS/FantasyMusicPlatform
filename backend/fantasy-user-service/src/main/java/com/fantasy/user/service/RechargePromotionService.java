package com.fantasy.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.user.entity.RechargePromotion;
import com.fantasy.user.mapper.RechargePromotionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 充值赠送活动（SRS VIP-01）。
 *
 * <p>后台可配置「满 N 星币送 M 星币」，充值入账时按当前生效活动自动加赠，
 * 赠送部分单独记一条钱包流水，便于对账。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RechargePromotionService {

    private final RechargePromotionMapper promotionMapper;

    /** 当前生效的活动（前台展示 + 充值匹配共用） */
    public List<RechargePromotion> activePromotions() {
        LocalDateTime now = LocalDateTime.now();
        return promotionMapper.selectList(new LambdaQueryWrapper<RechargePromotion>()
                .eq(RechargePromotion::getEnabled, 1)
                .and(w -> w.isNull(RechargePromotion::getStartTime).or().le(RechargePromotion::getStartTime, now))
                .and(w -> w.isNull(RechargePromotion::getEndTime).or().ge(RechargePromotion::getEndTime, now))
                .orderByAsc(RechargePromotion::getMinCoins));
    }

    /** 按充值星币数匹配赠送额（取满足条件里赠送最多的一个） */
    public RechargePromotion match(long coins) {
        return activePromotions().stream()
                .filter(p -> p.getMinCoins() != null && coins >= p.getMinCoins())
                .max((a, b) -> Integer.compare(a.getBonusCoins(), b.getBonusCoins()))
                .orElse(null);
    }

    /* ---------------------------- 后台配置 ---------------------------- */

    public List<RechargePromotion> listAll() {
        return promotionMapper.selectList(new LambdaQueryWrapper<RechargePromotion>()
                .orderByDesc(RechargePromotion::getEnabled)
                .orderByAsc(RechargePromotion::getMinCoins));
    }

    @Transactional(rollbackFor = Exception.class)
    public RechargePromotion save(RechargePromotion request) {
        if (!StringUtils.hasText(request.getName())) {
            throw new BizException("请填写活动名称");
        }
        if (request.getMinCoins() == null || request.getMinCoins() <= 0) {
            throw new BizException("最低充值星币数必须大于 0");
        }
        if (request.getBonusCoins() == null || request.getBonusCoins() <= 0) {
            throw new BizException("赠送星币数必须大于 0");
        }
        if (request.getStartTime() != null && request.getEndTime() != null
                && request.getEndTime().isBefore(request.getStartTime())) {
            throw new BizException("结束时间不能早于开始时间");
        }
        if (request.getEnabled() == null) {
            request.setEnabled(1);
        }
        if (request.getId() == null) {
            promotionMapper.insert(request);
        } else {
            promotionMapper.updateById(request);
        }
        log.info("[充值赠送] 保存活动 id={} name={} 满 {} 送 {}", request.getId(), request.getName(),
                request.getMinCoins(), request.getBonusCoins());
        return request;
    }

    @Transactional(rollbackFor = Exception.class)
    public void toggle(Long id, boolean enabled) {
        RechargePromotion promotion = promotionMapper.selectById(id);
        if (promotion == null) {
            throw new BizException("活动不存在");
        }
        promotion.setEnabled(enabled ? 1 : 0);
        promotionMapper.updateById(promotion);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        promotionMapper.deleteById(id);
    }
}
