package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.music.dto.AdSaveRequest;
import com.fantasy.music.dto.AdUnlockRequest;
import com.fantasy.music.entity.AdMaterial;
import com.fantasy.music.entity.AdPlayRecord;
import com.fantasy.music.entity.AdViewRecord;
import com.fantasy.music.mapper.AdClickRecordMapper;
import com.fantasy.music.mapper.AdMaterialMapper;
import com.fantasy.music.mapper.AdPlayRecordMapper;
import com.fantasy.music.mapper.AdViewRecordMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 广告投放与「看广告免费听」（SRS ADM-05 / VIP-05）。
 *
 * <p>规则（BR-13）：
 * <ul>
 *   <li>广告由后台投放（启用/停用/编辑），播放页随机取一条启用广告；</li>
 *   <li>观看 ≥15 秒才解锁，解锁只对当前歌曲有效、有效期 1 小时；</li>
 *   <li>同一用户同一首歌每天最多解锁 3 次。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdService {

    /** 解锁有效期（分钟） */
    private static final int UNLOCK_MINUTES = 60;
    /** 单次广告最少观看秒数 */
    private static final int MIN_WATCH_SECONDS = 15;
    /** 同一用户同一首歌每天最多解锁次数 */
    private static final int MAX_UNLOCKS_PER_DAY = 3;

    private final AdMaterialMapper adMapper;
    private final AdViewRecordMapper viewMapper;
    private final AdPlayRecordMapper playMapper;
    private final AdClickRecordMapper clickMapper;
    private final com.fantasy.music.mapper.MusicSongMapper songMapper;

    // ---------------------------------------------------------------- 用户侧

    /** 首页/榜单展示用：当前可投放的启用广告列表（未登录也可查看；按权重倒序） */
    public List<Map<String, Object>> activeAds() {
        LocalDateTime now = LocalDateTime.now();
        List<AdMaterial> ads = adMapper.selectList(new LambdaQueryWrapper<AdMaterial>()
                .eq(AdMaterial::getStatus, "ENABLED")
                .orderByDesc(AdMaterial::getWeight)
                .orderByDesc(AdMaterial::getId));
        return ads.stream()
                .filter(ad -> ad.getStartTime() == null || !ad.getStartTime().isAfter(now))
                .filter(ad -> ad.getEndTime() == null || !ad.getEndTime().isBefore(now))
                .filter(ad -> ad.getBudgetCoin() == null || ad.getBudgetCoin() <= 0
                        || viewCount(ad.getId()) < ad.getBudgetCoin())
                .map(this::toPublicMap)
                .toList();
    }

    /** 广告对外展示字段（首页 / 播放页共用，不暴露预算等后台字段） */
    private Map<String, Object> toPublicMap(AdMaterial ad) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", ad.getId());
        result.put("title", ad.getTitle());
        result.put("advertiser", ad.getAdvertiser());
        result.put("coverUrl", ad.getCoverUrl());
        result.put("videoUrl", ad.getVideoUrl());
        result.put("linkUrl", ad.getLinkUrl());
        result.put("adType", ad.getAdType());
        result.put("durationSeconds", Math.max(MIN_WATCH_SECONDS, ad.getDurationSeconds() == null
                ? MIN_WATCH_SECONDS : ad.getDurationSeconds()));
        result.put("minWatchSeconds", MIN_WATCH_SECONDS);
        return result;
    }

    /** 随机取一条启用中的广告（播放页展示用；过滤投放时间与预算） */
    public Map<String, Object> nextAd() {
        LocalDateTime now = LocalDateTime.now();
        List<AdMaterial> ads = adMapper.selectList(new LambdaQueryWrapper<AdMaterial>()
                .eq(AdMaterial::getStatus, "ENABLED"));
        // 投放时间窗口过滤（为空表示不限）
        ads = ads.stream()
                .filter(ad -> ad.getStartTime() == null || !ad.getStartTime().isAfter(now))
                .filter(ad -> ad.getEndTime() == null || !ad.getEndTime().isBefore(now))
                // 预算耗尽停投：预算按每次观看 1 星币计，0 表示不限
                .filter(ad -> ad.getBudgetCoin() == null || ad.getBudgetCoin() <= 0
                        || playCount(ad.getId()) < ad.getBudgetCoin())
                .toList();
        if (ads.isEmpty()) {
            return null;
        }
        // 有视频广告时优先在视频广告里轮播（会员歌曲播放页观看的是广告视频）
        List<AdMaterial> videos = ads.stream()
                .filter(ad -> StringUtils.hasText(ad.getVideoUrl()))
                .toList();
        if (!videos.isEmpty()) {
            ads = videos;
        }
        // 每周均衡：优先选本周有效播放量最少的广告，同档内随机，避免某条广告长期霸屏
        LocalDateTime weekStart = LocalDate.now()
                .with(java.time.DayOfWeek.MONDAY).atStartOfDay();
        Map<Long, Long> weekly = new LinkedHashMap<>();
        long min = Long.MAX_VALUE;
        for (AdMaterial ad : ads) {
            long count = weeklyCount(ad.getId(), weekStart);
            weekly.put(ad.getId(), count);
            min = Math.min(min, count);
        }
        final long minCount = min;
        List<AdMaterial> balanced = ads.stream()
                .filter(ad -> weekly.get(ad.getId()) == minCount)
                .toList();
        AdMaterial chosen = balanced.get(ThreadLocalRandom.current().nextInt(balanced.size()));
        return toPublicMap(chosen);
    }

    /** 某条广告在指定时间之后的有效播放量（满 15 秒） */
    private long weeklyCount(Long adId, LocalDateTime from) {
        Long count = playMapper.selectCount(new LambdaQueryWrapper<AdPlayRecord>()
                .eq(AdPlayRecord::getAdId, adId)
                .eq(AdPlayRecord::getCounted, 1)
                .ge(AdPlayRecord::getCreateTime, from));
        return count == null ? 0 : count;
    }

    /** 某条广告累计有效播放量（满 15 秒才计） */
    public long playCount(Long adId) {
        Long count = playMapper.selectCount(new LambdaQueryWrapper<AdPlayRecord>()
                .eq(AdPlayRecord::getAdId, adId)
                .eq(AdPlayRecord::getCounted, 1));
        return count == null ? 0 : count;
    }

    /** 用户中途退出广告：未满 15 秒只记一次尝试，满 15 秒计一次有效播放 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> recordExit(Long userId, Long adId, Long songId, int watchedSeconds) {
        if (adId == null) {
            throw new BizException("广告ID不能为空");
        }
        int watched = Math.max(0, watchedSeconds);
        recordPlay(userId, adId, songId, watched);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("adId", adId);
        result.put("watchedSeconds", watched);
        result.put("counted", watched >= MIN_WATCH_SECONDS);
        return result;
    }

    private void recordPlay(Long userId, Long adId, Long songId, int watchedSeconds) {
        if (adId == null || userId == null) {
            return;
        }
        AdPlayRecord record = new AdPlayRecord();
        record.setAdId(adId);
        record.setUserId(userId);
        record.setSongId(songId);
        record.setWatchedSeconds(Math.max(0, watchedSeconds));
        record.setCounted(watchedSeconds >= MIN_WATCH_SECONDS ? 1 : 0);
        playMapper.insert(record);
    }

    /** 广告点击上报（用于 CTR = 点击 / 播放尝试） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> recordClick(Long userId, Long adId, Long songId) {
        if (adId == null || userId == null) {
            throw new BizException("广告ID不能为空");
        }
        com.fantasy.music.entity.AdClickRecord record = new com.fantasy.music.entity.AdClickRecord();
        record.setAdId(adId);
        record.setUserId(userId);
        record.setSongId(songId);
        clickMapper.insert(record);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("adId", adId);
        result.put("counted", true);
        return result;
    }

    /** 广告数据面板：每条广告本周 / 累计有效播放、尝试次数、平均观看时长、完播率 */
    public Map<String, Object> stats() {
        List<AdMaterial> ads = adMapper.selectList(new LambdaQueryWrapper<AdMaterial>()
                .orderByDesc(AdMaterial::getId));
        LocalDateTime weekStart = LocalDate.now()
                .with(java.time.DayOfWeek.MONDAY).atStartOfDay();
        List<Map<String, Object>> rows = new java.util.ArrayList<>();
        long totalPlays = 0;
        long totalAttempts = 0;
        long totalWeekly = 0;
        long totalClicks = 0;
        for (AdMaterial ad : ads) {
            long plays = playMapper.countedPlays(ad.getId());
            long attempts = playMapper.attempts(ad.getId());
            long weekly = weeklyCount(ad.getId(), weekStart);
            double avg = playMapper.avgWatchedSeconds(ad.getId());
            long clicks = clickMapper.clicks(ad.getId());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("adId", ad.getId());
            row.put("title", ad.getTitle());
            row.put("status", ad.getStatus());
            row.put("adType", ad.getAdType());
            row.put("videoUrl", ad.getVideoUrl());
            row.put("weeklyPlays", weekly);
            row.put("totalPlays", plays);
            row.put("attempts", attempts);
            row.put("avgWatchedSeconds", Math.round(avg * 10) / 10.0);
            row.put("completionRate", attempts == 0 ? 0 : Math.round(plays * 1000.0 / attempts) / 10.0);
            row.put("clicks", clicks);
            row.put("ctr", attempts == 0 ? 0 : Math.round(clicks * 1000.0 / attempts) / 10.0);
            // 一次有效播放 = 0.1 元广告收入
            row.put("revenueYuan", Math.round(plays * 10.0) / 100.0);
            rows.add(row);
            totalPlays += plays;
            totalAttempts += attempts;
            totalWeekly += weekly;
            totalClicks += clicks;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("weekStart", weekStart.toLocalDate().toString());
        result.put("rows", rows);
        result.put("totalPlays", totalPlays);
        result.put("totalAttempts", totalAttempts);
        result.put("totalWeeklyPlays", totalWeekly);
        result.put("completionRate", totalAttempts == 0 ? 0
                : Math.round(totalPlays * 1000.0 / totalAttempts) / 10.0);
        result.put("totalClicks", totalClicks);
        result.put("totalRevenueYuan", Math.round(totalPlays * 10.0) / 100.0);
        result.put("ctr", totalAttempts == 0 ? 0
                : Math.round(totalClicks * 1000.0 / totalAttempts) / 10.0);
        return result;
    }

    /** 看广告解锁单曲：返回 { songId, unlockedUntil, todayUsed, maxPerDay } */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> unlock(Long userId, AdUnlockRequest request) {
        if (userId == null) {
            throw new BizException("请先登录后再观看广告解锁");
        }
        int watched = request.getWatchedSeconds() == null ? 0 : request.getWatchedSeconds();
        if (watched < MIN_WATCH_SECONDS) {
            throw new BizException("观看广告需满 " + MIN_WATCH_SECONDS + " 秒才能解锁");
        }
        // 仅会员歌曲（VIP/SVIP）支持广告解锁；收费单曲必须购买
        com.fantasy.music.entity.MusicSong target = songMapper.selectById(request.getSongId());
        if (target == null) {
            throw new BizException("歌曲不存在或已下架");
        }
        int level = target.getSongLevel() == null ? 0 : target.getSongLevel();
        if (level == 3) {
            throw new BizException("收费单曲不支持看广告，请购买后畅听");
        }
        if (level == 0) {
            throw new BizException("免费歌曲无需广告解锁");
        }
        LocalDate today = LocalDate.now();
        LocalDateTime dayStart = today.atStartOfDay();
        Long used = viewMapper.selectCount(new LambdaQueryWrapper<AdViewRecord>()
                .eq(AdViewRecord::getUserId, userId)
                .eq(AdViewRecord::getSongId, request.getSongId())
                .ge(AdViewRecord::getCreateTime, dayStart));
        if (used != null && used >= MAX_UNLOCKS_PER_DAY) {
            throw new BizException("该歌曲今日广告解锁次数已用完（每天 " + MAX_UNLOCKS_PER_DAY + " 次）");
        }

        AdViewRecord record = new AdViewRecord();
        record.setUserId(userId);
        record.setSongId(request.getSongId());
        record.setAdId(request.getAdId());
        record.setWatchedSeconds(watched);
        LocalDateTime until = LocalDateTime.now().plusMinutes(UNLOCK_MINUTES);
        record.setUnlockExpireTime(until);
        viewMapper.insert(record);
        recordPlay(userId, request.getAdId(), request.getSongId(), watched);

        log.info("[广告解锁] userId={} songId={} adId={} 观看={}s 有效至 {}",
                userId, request.getSongId(), request.getAdId(), watched, until);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("songId", request.getSongId());
        result.put("unlockedUntil", until);
        result.put("todayUsed", (used == null ? 0 : used) + 1);
        result.put("maxPerDay", MAX_UNLOCKS_PER_DAY);
        return result;
    }

    /** 当前用户对该歌曲的广告解锁信息：{ unlocked, expireTime } */
    public Map<String, Object> unlockInfo(Long userId, Long songId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("songId", songId);
        if (userId == null || songId == null) {
            result.put("unlocked", false);
            return result;
        }
        AdViewRecord latest = viewMapper.selectOne(new LambdaQueryWrapper<AdViewRecord>()
                .eq(AdViewRecord::getUserId, userId)
                .eq(AdViewRecord::getSongId, songId)
                .gt(AdViewRecord::getUnlockExpireTime, LocalDateTime.now())
                .orderByDesc(AdViewRecord::getId)
                .last("limit 1"));
        result.put("unlocked", latest != null);
        result.put("expireTime", latest == null ? null : latest.getUnlockExpireTime());
        return result;
    }
    /** 当前用户对该歌曲是否有有效的广告解锁（播放权益判定用） */
    public boolean isUnlocked(Long userId, Long songId) {
        if (userId == null || songId == null) {
            return false;
        }
        Long count = viewMapper.selectCount(new LambdaQueryWrapper<AdViewRecord>()
                .eq(AdViewRecord::getUserId, userId)
                .eq(AdViewRecord::getSongId, songId)
                .gt(AdViewRecord::getUnlockExpireTime, LocalDateTime.now()));
        return count != null && count > 0;
    }

    // ---------------------------------------------------------------- 后台

    public PageResult<AdMaterial> adminList(String status, int page, int size) {
        LambdaQueryWrapper<AdMaterial> wrapper = new LambdaQueryWrapper<AdMaterial>()
                .eq(StringUtils.hasText(status), AdMaterial::getStatus,
                        StringUtils.hasText(status) ? status.trim().toUpperCase(Locale.ROOT) : null)
                .orderByDesc(AdMaterial::getId);
        Page<AdMaterial> p = adMapper.selectPage(new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 50)), wrapper);
        p.getRecords().forEach(ad -> {
            ad.setViewCount(viewCount(ad.getId()));
            ad.setPlayCount(playCount(ad.getId()));
        });
        return PageResult.of(p.getRecords(), p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 某条广告累计观看次数（投放预算消耗口径） */
    public long viewCount(Long adId) {
        Long count = viewMapper.selectCount(new LambdaQueryWrapper<AdViewRecord>()
                .eq(AdViewRecord::getAdId, adId));
        return count == null ? 0 : count;
    }

    @Transactional(rollbackFor = Exception.class)
    public AdMaterial create(Long adminId, AdSaveRequest request) {
        AdMaterial ad = new AdMaterial();
        apply(ad, request);
        ad.setCreateBy(adminId);
        adMapper.insert(ad);
        log.info("[广告投放] 管理员 {} 新建广告 {}「{}」", adminId, ad.getId(), ad.getTitle());
        return adMapper.selectById(ad.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public AdMaterial update(Long id, AdSaveRequest request) {
        AdMaterial ad = requireAd(id);
        apply(ad, request);
        adMapper.updateById(ad);
        return adMapper.selectById(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        requireAd(id);
        adMapper.deleteById(id);
        log.info("[广告投放] 删除广告 {}", id);
    }

    /** 启用 / 停用 */
    @Transactional(rollbackFor = Exception.class)
    public AdMaterial toggleStatus(Long id, String status) {
        AdMaterial ad = requireAd(id);
        String target = StringUtils.hasText(status) ? status.trim().toUpperCase(Locale.ROOT) : "";
        if (!"ENABLED".equals(target) && !"DISABLED".equals(target)) {
            throw new BizException("状态只能是 ENABLED 或 DISABLED");
        }
        AdMaterial update = new AdMaterial();
        update.setId(ad.getId());
        update.setStatus(target);
        adMapper.updateById(update);
        return adMapper.selectById(id);
    }

    private void apply(AdMaterial ad, AdSaveRequest request) {
        ad.setTitle(request.getTitle().trim());
        ad.setAdvertiser(trimToNull(request.getAdvertiser()));
        ad.setCoverUrl(trimToNull(request.getCoverUrl()));
        ad.setVideoUrl(trimToNull(request.getVideoUrl()));
        ad.setLinkUrl(trimToNull(request.getLinkUrl()));
        int duration = request.getDurationSeconds() == null ? MIN_WATCH_SECONDS : request.getDurationSeconds();
        ad.setDurationSeconds(Math.max(MIN_WATCH_SECONDS, duration));
        String status = StringUtils.hasText(request.getStatus())
                ? request.getStatus().trim().toUpperCase(Locale.ROOT) : "ENABLED";
        if (!"ENABLED".equals(status) && !"DISABLED".equals(status)) {
            throw new BizException("状态只能是 ENABLED 或 DISABLED");
        }
        ad.setStatus(status);
        ad.setWeight(request.getWeight() == null ? 1 : Math.max(1, request.getWeight()));
        String type = StringUtils.hasText(request.getAdType())
                ? request.getAdType().trim().toUpperCase(Locale.ROOT) : "REWARD";
        if (!"REWARD".equals(type) && !"BANNER".equals(type) && !"SPLASH".equals(type)) {
            throw new BizException("广告类型只能是 REWARD / BANNER / SPLASH");
        }
        ad.setAdType(type);
        ad.setBudgetCoin(request.getBudgetCoin() == null ? 0L : Math.max(0L, request.getBudgetCoin()));
        if (request.getStartTime() != null && request.getEndTime() != null
                && request.getEndTime().isBefore(request.getStartTime())) {
            throw new BizException("投放结束时间不能早于开始时间");
        }
        ad.setStartTime(request.getStartTime());
        ad.setEndTime(request.getEndTime());
    }

    private AdMaterial requireAd(Long id) {
        AdMaterial ad = adMapper.selectById(id);
        if (ad == null) {
            throw new BizException("广告不存在");
        }
        return ad;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
