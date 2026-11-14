package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.music.entity.Gift;
import com.fantasy.music.mapper.GiftMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 打赏礼物目录（SRS SET-01）：后台维护、前台展示可选礼物。
 */
@Service
@RequiredArgsConstructor
public class GiftService {

    private final GiftMapper giftMapper;

    /** 启用中的礼物（按排序号升序） */
    public List<Gift> listEnabled() {
        return giftMapper.selectList(new LambdaQueryWrapper<Gift>()
                .eq(Gift::getStatus, "ENABLED")
                .orderByAsc(Gift::getSortNo)
                .orderByAsc(Gift::getId));
    }

    /** 校验礼物可用并返回 */
    public Gift requireEnabled(Long id) {
        Gift gift = id == null ? null : giftMapper.selectById(id);
        if (gift == null || !"ENABLED".equals(gift.getStatus())) {
            throw new BizException("礼物不存在或已下架");
        }
        return gift;
    }
}
