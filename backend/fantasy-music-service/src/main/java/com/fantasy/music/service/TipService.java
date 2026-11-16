package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.music.client.UserClient;
import com.fantasy.music.dto.TipCreateRequest;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.entity.Tip;
import com.fantasy.music.mapper.SingerInfoMapper;
import com.fantasy.music.mapper.TipMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 打赏歌手（SRS SET-01）。
 *
 * <p>星币从买家钱包扣（user-service 是钱包唯一写入口），成功后写 {@code t_tip}；
 * 不能给自己打赏；歌手累计打赏金额在创作者中心看板汇总展示。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TipService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final TipMapper tipMapper;
    private final SingerInfoMapper singerMapper;
    private final UserClient userClient;
    private final IncomeService incomeService;
    private final GiftService giftService;

    /** 打赏：返回 { tipId, singerId, coins, balance } */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> tip(Long userId, TipCreateRequest request) {
        if (userId == null) {
            throw new BizException("请先登录后再打赏");
        }
        SingerInfo singer = singerMapper.selectById(request.getSingerId());
        if (singer == null) {
            throw new BizException("歌手不存在");
        }
        if (userId.equals(singer.getUserId())) {
            throw new BizException("不能给自己打赏");
        }
        // 礼物打赏（SRS SET-01）：按「礼物单价 × 数量」计算，单次上限 100000 星币
        com.fantasy.music.entity.Gift gift = null;
        int quantity = 1;
        long coins;
        if (request.getGiftId() != null) {
            gift = giftService.requireEnabled(request.getGiftId());
            quantity = request.getQuantity() == null ? 1 : request.getQuantity();
            if (quantity < 1 || quantity > 99) {
                throw new BizException("礼物数量只能是 1~99");
            }
            coins = gift.getPriceCoin() * quantity;
        } else {
            coins = request.getCoins() == null ? 0 : request.getCoins();
        }
        if (coins <= 0) {
            throw new BizException("打赏金额必须大于 0");
        }
        if (coins > 100000) {
            throw new BizException("单次打赏最多 100000 星币");
        }

        String tradeNo = "TIP" + LocalDateTime.now().format(TIME_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
        Map<String, Object> spendBody = new LinkedHashMap<>();
        spendBody.put("userId", userId);
        spendBody.put("coins", coins);
        spendBody.put("bizNo", tradeNo);
        spendBody.put("remark", "打赏歌手 " + singer.getName());
        Result<Map<String, Object>> resp = userClient.spend(spendBody);
        Map<String, Object> data = resp == null ? null : resp.getData();
        if (data == null || !Boolean.TRUE.equals(data.get("paid"))) {
            String message = (resp == null || resp.getMessage() == null) ? "星币余额不足，请先充值" : resp.getMessage();
            throw new BizException(1006, message);
        }

        Tip tip = new Tip();
        tip.setFromUserId(userId);
        tip.setFromUserName(displayName(userId));
        tip.setSingerId(singer.getId());
        tip.setSongId(request.getSongId());
        tip.setCoins(coins);
        if (gift != null) {
            tip.setGiftId(gift.getId());
            tip.setGiftName(gift.getName());
            tip.setQuantity(quantity);
        } else {
            tip.setQuantity(1);
        }
        tip.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);
        tip.setTradeNo(tradeNo);
        tipMapper.insert(tip);
        // 打赏收入按 50% 分成计入歌手收益账单（SRS SET-03），结算后才可提现
        incomeService.recordTip(singer.getId(), coins, tradeNo);
        log.info("[打赏] 用户 {} 打赏歌手 {}（id={}）{} 星币，流水={}",
                userId, singer.getName(), singer.getId(), coins, tradeNo);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tipId", tip.getId());
        result.put("singerId", singer.getId());
        result.put("singerName", singer.getName());
        result.put("coins", coins);
        if (gift != null) {
            result.put("giftId", gift.getId());
            result.put("giftName", gift.getName());
            result.put("quantity", quantity);
        }
        result.put("balance", data.get("balance"));
        return result;
    }

    /** 歌手累计打赏：{ totalCoins, count } */
    public Map<String, Object> summary(Long singerId) {
        if (singerMapper.selectById(singerId) == null) {
            throw new BizException("歌手不存在");
        }
        Long count = tipMapper.selectCount(new LambdaQueryWrapper<Tip>().eq(Tip::getSingerId, singerId));
        List<Tip> tips = tipMapper.selectList(new LambdaQueryWrapper<Tip>()
                .eq(Tip::getSingerId, singerId)
                .select(Tip::getCoins));
        long total = tips.stream().mapToLong(t -> t.getCoins() == null ? 0 : t.getCoins()).sum();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("singerId", singerId);
        result.put("totalCoins", total);
        result.put("count", count == null ? 0 : count);
        return result;
    }

    /** 我打赏过的记录（含歌手名与留言） */
    public PageResult<Map<String, Object>> mine(Long userId, int page, int size) {
        Page<Tip> p = tipMapper.selectPage(new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 50)),
                new LambdaQueryWrapper<Tip>().eq(Tip::getFromUserId, userId).orderByDesc(Tip::getId));
        List<Map<String, Object>> records = p.getRecords().stream().map(t -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", t.getId());
            row.put("singerId", t.getSingerId());
            SingerInfo singer = singerMapper.selectById(t.getSingerId());
            row.put("singerName", singer == null ? null : singer.getName());
            row.put("songId", t.getSongId());
            row.put("coins", t.getCoins());
            row.put("remark", t.getRemark());
            row.put("createTime", t.getCreateTime());
            return row;
        }).toList();
        return PageResult.of(records, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 歌手累计打赏星币（创作者看板用） */
    public long totalReceived(Long singerId) {
        if (singerId == null) {
            return 0L;
        }
        List<Tip> tips = tipMapper.selectList(new LambdaQueryWrapper<Tip>()
                .eq(Tip::getSingerId, singerId)
                .select(Tip::getCoins));
        return tips.stream().mapToLong(t -> t.getCoins() == null ? 0 : t.getCoins()).sum();
    }

    // ---------------------------------------------------------------- 送礼播报（SRS SET-01）

    /**
     * 送礼播报：最近打赏记录（可按歌手过滤），公开给所有人看。
     *
     * <p>返回送礼人昵称、礼物、数量、留言、歌手与感谢回复；
     * viewerId 非空时额外返回 canReply（歌手本人或送礼人可以回复感谢）。</p>
     */
    public List<Map<String, Object>> feed(Long singerId, int limit, Long viewerId) {
        int size = Math.min(Math.max(limit, 1), 50);
        LambdaQueryWrapper<Tip> wrapper = new LambdaQueryWrapper<Tip>()
                .eq(singerId != null, Tip::getSingerId, singerId)
                .orderByDesc(Tip::getId)
                .last("limit " + size);
        List<Tip> tips = tipMapper.selectList(wrapper);
        Map<Long, SingerInfo> singerCache = new LinkedHashMap<>();
        List<Map<String, Object>> rows = new java.util.ArrayList<>();
        for (Tip tip : tips) {
            SingerInfo singer = singerCache.computeIfAbsent(tip.getSingerId(), singerMapper::selectById);
            rows.add(feedItem(tip, singer, viewerId));
        }
        return rows;
    }

    /** 歌手 / 送礼人回复感谢（1~500 字，可覆盖原回复） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reply(Long userId, Long tipId, String content) {
        if (userId == null) {
            throw new BizException("请先登录后再回复");
        }
        Tip tip = tipMapper.selectById(tipId);
        if (tip == null) {
            throw new BizException("打赏记录不存在");
        }
        String text = content == null ? "" : content.trim();
        if (!StringUtils.hasText(text)) {
            throw new BizException("请填写感谢内容");
        }
        if (text.length() > 500) {
            throw new BizException("感谢内容最多 500 字");
        }
        SingerInfo singer = singerMapper.selectById(tip.getSingerId());
        boolean singerOwner = singer != null && userId.equals(singer.getUserId());
        boolean sender = userId.equals(tip.getFromUserId());
        if (!singerOwner && !sender) {
            throw new BizException(403, "只有歌手本人或送礼人可以回复感谢");
        }
        String replyName = singerOwner ? singer.getName()
                : (StringUtils.hasText(tip.getFromUserName()) ? tip.getFromUserName() : displayName(userId));

        Tip update = new Tip();
        update.setId(tip.getId());
        update.setReplyContent(text);
        update.setReplyBy(userId);
        update.setReplyByName(replyName);
        update.setReplyTime(LocalDateTime.now());
        tipMapper.updateById(update);
        log.info("[送礼播报] 用户 {} 回复打赏 {}：{}", userId, tipId, text);
        return feedItem(tipMapper.selectById(tipId), singer, userId);
    }

    private Map<String, Object> feedItem(Tip tip, SingerInfo singer, Long viewerId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", tip.getId());
        row.put("singerId", tip.getSingerId());
        row.put("singerName", singer == null ? null : singer.getName());
        row.put("fromUserId", tip.getFromUserId());
        row.put("fromUserName", StringUtils.hasText(tip.getFromUserName())
                ? tip.getFromUserName() : "用户" + tip.getFromUserId());
        row.put("songId", tip.getSongId());
        row.put("coins", tip.getCoins());
        row.put("giftId", tip.getGiftId());
        row.put("giftName", tip.getGiftName());
        row.put("quantity", tip.getQuantity() == null ? 1 : tip.getQuantity());
        row.put("remark", tip.getRemark());
        row.put("createTime", tip.getCreateTime());
        row.put("replyContent", tip.getReplyContent());
        row.put("replyByName", tip.getReplyByName());
        row.put("replyTime", tip.getReplyTime());
        boolean canReply = viewerId != null && (viewerId.equals(tip.getFromUserId())
                || (singer != null && viewerId.equals(singer.getUserId())));
        row.put("canReply", canReply);
        return row;
    }

    private String displayName(Long userId) {
        try {
            String name = tipMapper.userName(userId);
            return StringUtils.hasText(name) ? name : "用户" + userId;
        } catch (Exception e) {
            return "用户" + userId;
        }
    }
}
