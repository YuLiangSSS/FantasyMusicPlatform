package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.Result;
import com.fantasy.music.client.UserClient;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.SongPurchase;
import com.fantasy.music.mapper.MusicSongMapper;
import com.fantasy.music.mapper.SongPurchaseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 收费单曲购买（SRS VIP-03）。
 *
 * <p>曲库（catalog）持有价格与购买记录，钱包仍在 user-service：
 * 下单时先校验曲目级别与价格，再调 user-service 内部接口扣星币，
 * 扣费成功后写 {@code t_song_purchase}；重复购买直接返回已拥有。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SongPurchaseService {

    /** 收费单曲的级别值（SRS song_level=3） */
    public static final int LEVEL_PAID = 3;

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final MusicSongMapper songMapper;
    private final SongPurchaseMapper purchaseMapper;
    private final UserClient userClient;
    private final IncomeService incomeService;

    /** 某用户是否已购买该歌曲（用于播放 / 下载权益判定） */
    public boolean owned(Long userId, Long songId) {
        if (userId == null || songId == null) {
            return false;
        }
        Long count = purchaseMapper.selectCount(new LambdaQueryWrapper<SongPurchase>()
                .eq(SongPurchase::getUserId, userId)
                .eq(SongPurchase::getSongId, songId));
        return count != null && count > 0;
    }

    /** 批量查询已购歌曲ID（前端一次取回列表里已购的歌） */
    public List<Long> ownedSongIds(Long userId, List<Long> songIds) {
        if (userId == null || songIds == null || songIds.isEmpty()) {
            return Collections.emptyList();
        }
        return purchaseMapper.selectList(new LambdaQueryWrapper<SongPurchase>()
                        .eq(SongPurchase::getUserId, userId)
                        .in(SongPurchase::getSongId, songIds))
                .stream().map(SongPurchase::getSongId).distinct().toList();
    }

    /** 购买收费单曲：返回 { owned, songId, priceCoin, balance? } */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> purchase(Long userId, Long songId) {
        if (userId == null) {
            throw new BizException("请先登录后再购买");
        }
        MusicSong song = songMapper.selectById(songId);
        if (song == null) {
            throw new BizException("歌曲不存在或已下架");
        }
        int level = song.getSongLevel() == null ? 0 : song.getSongLevel();
        if (level != LEVEL_PAID) {
            throw new BizException("该歌曲无需购买");
        }
        long price = song.getPriceCoin() == null ? 0L : song.getPriceCoin();
        if (price <= 0) {
            throw new BizException("歌曲价格未设置，请联系平台");
        }
        if (owned(userId, songId)) {
            return result(songId, price, true);
        }

        String tradeNo = "SONG" + LocalDateTime.now().format(TIME_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
        Map<String, Object> spendBody = new LinkedHashMap<>();
        spendBody.put("userId", userId);
        spendBody.put("coins", price);
        spendBody.put("bizNo", tradeNo);
        spendBody.put("remark", "购买单曲《" + song.getTitle() + "》");
        Result<Map<String, Object>> resp = userClient.spend(spendBody);
        Map<String, Object> data = resp == null ? null : resp.getData();
        if (data == null || !Boolean.TRUE.equals(data.get("paid"))) {
            String message = (resp == null || resp.getMessage() == null) ? "星币余额不足，请先充值" : resp.getMessage();
            throw new BizException(1006, message);
        }

        SongPurchase record = new SongPurchase();
        record.setUserId(userId);
        record.setSongId(songId);
        record.setPriceCoin(price);
        record.setTradeNo(tradeNo);
        boolean inserted = true;
        try {
            purchaseMapper.insert(record);
        } catch (DuplicateKeyException e) {
            // 并发下另一个请求已经写入：视为已拥有，不再重复记收益
            inserted = false;
            log.info("[单曲购买] 并发重复购买 userId={} songId={}", userId, songId);
        }
        if (inserted) {
            // 收费单曲按比例给歌手记收益（待结算）
            incomeService.recordPurchase(song.getArtistId(), price, tradeNo);
        }
        log.info("[单曲购买] 用户 {} 购买《{}》songId={} 价格={} 流水={}", userId, song.getTitle(), songId, price, tradeNo);
        Map<String, Object> result = result(songId, price, true);
        result.put("balance", data.get("balance"));
        return result;
    }

    /** 已购歌曲ID（按用户）用于前端批量标记 */
    public Set<Long> ownedSet(Long userId, List<Long> songIds) {
        return ownedSongIds(userId, songIds).stream().collect(Collectors.toSet());
    }

    private Map<String, Object> result(Long songId, long price, boolean owned) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("songId", songId);
        result.put("priceCoin", price);
        result.put("owned", owned);
        return result;
    }

    /** 供播放权益组装（level + 已购） */
    public boolean paidAndUnowned(SongVO song, Long userId) {
        if (song == null) {
            return false;
        }
        int level = song.getSongLevel() == null ? 0 : song.getSongLevel();
        return level == LEVEL_PAID && !owned(userId, song.getId());
    }

    /** 空列表守卫，便于调用方直接透传 */
    public List<Long> normalize(List<Long> ids) {
        return ids == null ? new ArrayList<>() : ids;
    }
}
