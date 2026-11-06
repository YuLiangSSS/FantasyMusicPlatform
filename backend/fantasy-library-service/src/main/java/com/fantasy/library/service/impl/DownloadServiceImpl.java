package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.client.UserClient;
import com.fantasy.library.dto.DownloadItemVO;
import com.fantasy.library.entity.PlayDownloadRecord;
import com.fantasy.library.mapper.PlayDownloadRecordMapper;
import com.fantasy.library.service.DownloadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 下载记录与离线有效期：VIP 专属歌曲仅 VIP 可下载；离线有效期 VIP 30 天、普通用户 7 天，重新下载自动刷新。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DownloadServiceImpl implements DownloadService {

    /** 普通用户离线有效期（天） */
    private static final int VALIDITY_NORMAL_DAYS = 7;
    /** VIP 离线有效期（天） */
    private static final int VALIDITY_VIP_DAYS = 30;

    private final PlayDownloadRecordMapper downloadRecordMapper;
    private final MusicGateway musicGateway;
    private final UserClient userClient;

    @Override
    public void download(Long userId, Long songId) {
        SongVO song = musicGateway.song(songId);
        boolean vip = isActiveVip(userId);
        int level = song.getSongLevel() == null ? 0 : song.getSongLevel();
        if ((level == 1 || level == 2) && !vip) {
            throw new BizException(403, "VIP 专属歌曲，开通 VIP 后可下载");
        }
        if (level == 3 && !musicGateway.purchased(userId, songId)) {
            throw new BizException(403, "收费单曲，购买后可下载");
        }
        LocalDateTime expire = LocalDateTime.now().plusDays(vip ? VALIDITY_VIP_DAYS : VALIDITY_NORMAL_DAYS);
        PlayDownloadRecord exist = downloadRecordMapper.selectOne(new LambdaQueryWrapper<PlayDownloadRecord>()
                .eq(PlayDownloadRecord::getUserId, userId)
                .eq(PlayDownloadRecord::getSongId, songId)
                .last("limit 1"));
        if (exist == null) {
            PlayDownloadRecord record = new PlayDownloadRecord();
            record.setUserId(userId);
            record.setSongId(songId);
            record.setExpireTime(expire);
            downloadRecordMapper.insert(record);
        } else {
            // 重复下载刷新离线有效期
            exist.setExpireTime(expire);
            downloadRecordMapper.updateById(exist);
        }
        log.info("[下载记录] userId={} songId={} expire={}", userId, songId, expire);
    }

    @Override
    public List<DownloadItemVO> list(Long userId) {
        List<PlayDownloadRecord> records = downloadRecordMapper.selectList(
                new LambdaQueryWrapper<PlayDownloadRecord>()
                        .eq(PlayDownloadRecord::getUserId, userId)
                        .orderByDesc(PlayDownloadRecord::getUpdateTime));
        if (records.isEmpty()) {
            return List.of();
        }
        List<Long> ids = records.stream().map(PlayDownloadRecord::getSongId).toList();
        Map<Long, SongVO> songMap = musicGateway.songs(ids).stream()
                .collect(java.util.stream.Collectors.toMap(SongVO::getId, s -> s));
        LocalDateTime now = LocalDateTime.now();
        List<DownloadItemVO> items = new ArrayList<>();
        for (PlayDownloadRecord record : records) {
            SongVO song = songMap.get(record.getSongId());
            if (song == null) {
                continue; // 曲库已下架的歌曲直接跳过
            }
            DownloadItemVO item = new DownloadItemVO();
            item.setSong(song);
            item.setExpireTime(record.getExpireTime());
            boolean expired = record.getExpireTime() == null || !record.getExpireTime().isAfter(now);
            item.setExpired(expired);
            item.setRemainingDays(expired ? 0
                    : Math.max(1, (int) Math.ceil(Duration.between(now, record.getExpireTime()).toHours() / 24.0)));
            items.add(item);
        }
        items.sort(Comparator.comparing((DownloadItemVO i) -> i.getSong().getId()).reversed());
        return items;
    }

    @Override
    public void remove(Long userId, Long songId) {
        downloadRecordMapper.delete(new LambdaQueryWrapper<PlayDownloadRecord>()
                .eq(PlayDownloadRecord::getUserId, userId)
                .eq(PlayDownloadRecord::getSongId, songId));
    }

    /** 查询用户 VIP 权益，Feign 失败按非 VIP 处理（宁可少给权益） */
    private boolean isActiveVip(Long userId) {
        try {
            var resp = userClient.vipStatus(userId);
            return resp != null && resp.isOk() && resp.getData() != null
                    && Boolean.TRUE.equals(resp.getData().get("vip"));
        } catch (Exception e) {
            log.warn("[下载记录] 查询 VIP 状态失败，按非 VIP 处理 userId={}", userId, e);
            return false;
        }
    }
}
