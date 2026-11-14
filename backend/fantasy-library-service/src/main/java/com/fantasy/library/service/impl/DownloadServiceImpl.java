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
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 下载记录与离线有效期。
 *
 * <p>SRS VIP-04：下载要带音质档位（标准 / 高品 / 无损），
 * 标准免费、高品需 VIP、无损需 SVIP；已购单曲永久有效（会员到期也不失效）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DownloadServiceImpl implements DownloadService {

    /** 普通用户离线有效期（天） */
    private static final int VALIDITY_NORMAL_DAYS = 7;
    /** 普通 VIP 离线有效期（天） */
    private static final int VALIDITY_VIP_DAYS = 30;
    /** 超级 SVIP 离线有效期（天） */
    private static final int VALIDITY_SVIP_DAYS = 90;

    public static final String QUALITY_STANDARD = "STANDARD";
    public static final String QUALITY_HQ = "HQ";
    public static final String QUALITY_LOSSLESS = "LOSSLESS";

    private static final Set<String> QUALITIES = Set.of(QUALITY_STANDARD, QUALITY_HQ, QUALITY_LOSSLESS);

    private final PlayDownloadRecordMapper downloadRecordMapper;
    private final MusicGateway musicGateway;
    private final UserClient userClient;

    @Override
    public void download(Long userId, Long songId, String quality) {
        SongVO song = musicGateway.song(songId);
        int memberLevel = activeVipLevel(userId);
        int level = song.getSongLevel() == null ? 0 : song.getSongLevel();
        if (level == 1 && memberLevel < 1) {
            throw new BizException(403, "会员专属歌曲，开通普通 VIP 或超级 SVIP 后可下载");
        }
        if (level == 2 && memberLevel < 2) {
            throw new BizException(403, "超级会员专属歌曲，开通 SVIP 后可下载");
        }
        boolean purchased = musicGateway.purchased(userId, songId);
        if (level == 3 && !purchased) {
            throw new BizException(403, "收费单曲，购买后可下载");
        }

        String normalized = normalizeQuality(quality);
        requireQualityPermission(normalized, memberLevel, purchased);

        // 已购单曲永久有效；其余按会员等级给离线有效期，并在会员到期时一并失效
        LocalDateTime expire = purchased ? null : validityEnd(userId, memberLevel);

        PlayDownloadRecord exist = downloadRecordMapper.selectOne(new LambdaQueryWrapper<PlayDownloadRecord>()
                .eq(PlayDownloadRecord::getUserId, userId)
                .eq(PlayDownloadRecord::getSongId, songId)
                .last("limit 1"));
        if (exist == null) {
            PlayDownloadRecord record = new PlayDownloadRecord();
            record.setUserId(userId);
            record.setSongId(songId);
            record.setExpireTime(expire);
            record.setQuality(normalized);
            downloadRecordMapper.insert(record);
        } else {
            // 重复下载刷新有效期与音质
            exist.setExpireTime(expire);
            exist.setQuality(normalized);
            downloadRecordMapper.updateById(exist);
        }
        log.info("[下载记录] userId={} songId={} quality={} expire={}", userId, songId, normalized,
                expire == null ? "永久" : expire);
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
            item.setQuality(record.getQuality() == null ? QUALITY_STANDARD : record.getQuality());
            boolean permanent = record.getExpireTime() == null;
            item.setPermanent(permanent);
            boolean expired = !permanent && !record.getExpireTime().isAfter(now);
            item.setExpired(expired);
            item.setRemainingDays(permanent ? -1 : expired ? 0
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

    /** 音质档位：空值按标准，非法值拒绝 */
    private String normalizeQuality(String quality) {
        if (quality == null || quality.isBlank()) {
            return QUALITY_STANDARD;
        }
        String value = quality.trim().toUpperCase(Locale.ROOT);
        if (!QUALITIES.contains(value)) {
            throw new BizException(400, "音质档位只能是 STANDARD / HQ / LOSSLESS");
        }
        return value;
    }

    /** 高品要 VIP、无损要 SVIP；已购单曲解锁无损 */
    private void requireQualityPermission(String quality, int memberLevel, boolean purchased) {
        if (QUALITY_HQ.equals(quality) && memberLevel < 1) {
            throw new BizException(403, "高品音质需要开通 VIP");
        }
        if (QUALITY_LOSSLESS.equals(quality) && memberLevel < 2 && !purchased) {
            throw new BizException(403, "无损音质需要开通超级 SVIP");
        }
    }

    /** 离线有效期：按会员等级给天数，且不超过会员本身的到期时间 */
    private LocalDateTime validityEnd(Long userId, int memberLevel) {
        int validityDays = memberLevel >= 2 ? VALIDITY_SVIP_DAYS
                : memberLevel == 1 ? VALIDITY_VIP_DAYS : VALIDITY_NORMAL_DAYS;
        LocalDateTime end = LocalDateTime.now().plusDays(validityDays);
        LocalDateTime vipExpire = vipExpireTime(userId);
        if (vipExpire != null && vipExpire.isBefore(end)) {
            return vipExpire;
        }
        return end;
    }

    /** 会员到期时间（拿不到就返回 null，不影响下载） */
    private LocalDateTime vipExpireTime(Long userId) {
        try {
            var resp = userClient.vipStatus(userId);
            if (resp == null || !resp.isOk() || resp.getData() == null) {
                return null;
            }
            Object raw = resp.getData().get("vipExpireTime");
            if (raw instanceof String text && !text.isBlank()) {
                return LocalDateTime.parse(text.replace(' ', 'T'));
            }
        } catch (Exception e) {
            log.debug("[下载记录] 查询会员到期时间失败 userId={}：{}", userId, e.getMessage());
        }
        return null;
    }

    /** 查询会员等级（0 非会员 / 1 普通 VIP / 2 超级 SVIP），Feign 失败按 0 处理 */
    private int activeVipLevel(Long userId) {
        try {
            var resp = userClient.vipStatus(userId);
            if (resp == null || !resp.isOk() || resp.getData() == null) {
                return 0;
            }
            Object raw = resp.getData().get("vipLevel");
            if (raw instanceof Number number) {
                return number.intValue();
            }
            // 兼容尚未升级的 user-service
            return Boolean.TRUE.equals(resp.getData().get("vip")) ? 1 : 0;
        } catch (Exception e) {
            log.warn("[下载记录] 查询会员等级失败，按非会员处理 userId={}", userId, e);
            return 0;
        }
    }
}
