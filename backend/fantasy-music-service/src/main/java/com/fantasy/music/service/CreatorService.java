package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.NotificationInternalRequest;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.client.AiAuditClient;
import com.fantasy.music.client.NotificationClient;
import com.fantasy.music.client.UserClient;
import com.fantasy.music.dto.CreatorProfileRequest;
import com.fantasy.music.dto.SongSaveRequest;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.mapper.CreatorStatMapper;
import com.fantasy.music.mapper.MusicSongMapper;
import com.fantasy.music.mapper.SingerInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 创作者中心（SVC-02 / CRE-01~03 的最小闭环）。
 *
 * <p>歌手就是平台用户：{@code cre_singer_info.user_id} 指向 {@code t_user.id}。
 * 普通用户「成为音乐人」后拿到自己的歌手资料与 ARTIST 身份，进而可以查看数据看板、
 * 维护自己的歌手资料、发布并管理自己的歌曲（发布仍走平台审核）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreatorService {

    private static final String REVIEW_DRAFT = "DRAFT";
    private static final String REVIEW_PENDING = "PENDING";
    private static final String REVIEW_APPROVED = "APPROVED";
    private static final String PUBLISH_PUBLISHED = "PUBLISHED";
    private static final String PUBLISH_UNPUBLISHED = "UNPUBLISHED";
    private static final String AI_SAFE = "SAFE";
    private static final String AI_VIOLATION = "VIOLATION";
    /** 同一歌手当日最多创建（发布草稿）的歌曲数（SRS CRE-02） */
    private static final int MAX_DAILY_SONGS = 20;

    private final SingerInfoMapper singerMapper;
    private final MusicSongMapper songMapper;
    private final CatalogAdminService catalogAdminService;
    private final CatalogIndexService indexService;
    private final UserClient userClient;
    private final TipService tipService;
    private final IncomeService incomeService;
    private final AiAuditClient aiAuditClient;
    private final SongAiAuditService songAiAuditService;
    private final NotificationClient notificationClient;
    private final AudioFileValidator audioFileValidator;
    private final CreatorStatMapper creatorStatMapper;
    private final org.springframework.data.redis.core.StringRedisTemplate redis;

    /** 当前登录用户对应的歌手资料；不是歌手返回 null */
    public SingerInfo mySinger(Long userId) {
        return singerMapper.selectOne(new LambdaQueryWrapper<SingerInfo>()
                .eq(SingerInfo::getUserId, userId)
                .last("limit 1"));
    }

    private SingerInfo requireSinger(Long userId) {
        SingerInfo singer = mySinger(userId);
        if (singer == null) {
            throw new BizException("你还没有开通音乐人身份，请先完成认证");
        }
        return singer;
    }

    /** 数据看板（CRE-01）：歌曲数 / 总播放 / 总收藏 / 播放排行 / 近 N 天播放趋势，未开通时返回 enrolled=false */
    public Map<String, Object> dashboard(Long userId, int days) {
        int range = days == 30 || days == 90 ? days : 7;
        Map<String, Object> result = new LinkedHashMap<>();
        SingerInfo singer = mySinger(userId);
        if (singer == null) {
            result.put("enrolled", false);
            return result;
        }
        List<MusicSong> songs = songsOf(singer.getId());
        long playTotal = songs.stream().mapToLong(s -> s.getPlayCount() == null ? 0 : s.getPlayCount()).sum();
        long favoriteTotal = songs.stream().mapToLong(s -> s.getFavoriteCount() == null ? 0 : s.getFavoriteCount()).sum();
        long published = songs.stream().filter(s -> PUBLISH_PUBLISHED.equals(s.getPublishStatus())).count();
        long pending = songs.stream().filter(s -> REVIEW_PENDING.equals(s.getReviewStatus())).count();

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("songTotal", songs.size());
        stats.put("playTotal", playTotal);
        stats.put("favoriteTotal", favoriteTotal);
        stats.put("publishedTotal", published);
        stats.put("pendingTotal", pending);
        stats.put("followerTotal", singer.getFollowerCount() == null ? 0L : singer.getFollowerCount());
        // 数据看板增强（SRS CRE-01）：区间有效播放（≥30s）与完播率、粉丝数
        java.time.LocalDate from = java.time.LocalDate.now().minusDays(range - 1L);
        String fromStr = from + " 00:00:00";
        long rangePlays = creatorStatMapper.playsSince(singer.getId(), fromStr);
        long effective = creatorStatMapper.effectiveSince(singer.getId(), fromStr);
        long completed = creatorStatMapper.completedSince(singer.getId(), fromStr);
        stats.put("followerTotal", creatorStatMapper.followerCount(singer.getId()));
        stats.put("effectivePlays", effective);
        stats.put("completedPlays", completed);
        stats.put("effectiveRate", rangePlays == 0 ? 0 : Math.round(effective * 1000.0 / rangePlays) / 10.0);
        stats.put("completionRate", rangePlays == 0 ? 0 : Math.round(completed * 1000.0 / rangePlays) / 10.0);

        List<Map<String, Object>> rank = new ArrayList<>();
        songs.stream()
                .sorted(Comparator.comparingLong((MusicSong s) -> s.getPlayCount() == null ? 0 : s.getPlayCount()).reversed())
                .limit(10)
                .forEach(s -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", s.getId());
                    row.put("title", s.getTitle());
                    row.put("playCount", s.getPlayCount());
                    row.put("favoriteCount", s.getFavoriteCount());
                    row.put("reviewStatus", s.getReviewStatus());
                    row.put("publishStatus", s.getPublishStatus());
                    rank.add(row);
                });

        // 收益：打赏 + 收费单曲分成进入收益账单（PENDING），管理员按月结算后可提现
        long tipTotal = tipService.totalReceived(singer.getId());
        Map<String, Object> income = new LinkedHashMap<>(incomeService.summary(singer));
        income.put("available", true);
        income.put("tipTotal", tipTotal);
        income.put("note", "打赏、购曲、会员收听平分与广告分成都会计入收益账单；收益按月结算，结算完成后可提现（档位 1000/5000/10000 星币）");

        result.put("enrolled", true);
        result.put("rangeDays", range);
        result.put("trend", playTrend(singer.getId(), range));
        result.put("profile", singer);
        result.put("stats", stats);
        result.put("songRank", rank);
        result.put("income", income);
        return result;
    }

    /** 我的歌曲（CRE-03 列表）：按更新时间倒序，含审核 / 发布状态 */
    public List<MusicSong> mySongs(Long userId) {
        SingerInfo singer = requireSinger(userId);
        return songsOf(singer.getId());
    }

    /** 开通音乐人身份：建歌手资料 + 升级 ARTIST 角色 */
    @Transactional(rollbackFor = Exception.class)
    public SingerInfo apply(Long userId, CreatorProfileRequest request) {
        if (mySinger(userId) != null) {
            throw new BizException("你已经开通了音乐人身份");
        }
        SingerInfo singer = buildSinger(null, userId, request);
        singerMapper.insert(singer);
        indexService.syncArtist(singer);
        try {
            userClient.upgradeToArtist(userId);
        } catch (Exception e) {
            // 歌手资料已经建好，不影响创作者中心使用；角色升级失败只记录，管理员可重试
            log.warn("[创作者中心] 升级 ARTIST 角色失败 userId={}：{}", userId, e.getMessage());
        }
        log.info("[创作者中心] 用户 {} 开通音乐人身份 singerId={} 艺名={}", userId, singer.getId(), singer.getName());
        return singer;
    }

    /** 维护自己的歌手资料 */
    @Transactional(rollbackFor = Exception.class)
    public SingerInfo updateProfile(Long userId, CreatorProfileRequest request) {
        SingerInfo singer = requireSinger(userId);
        SingerInfo updated = buildSinger(singer, userId, request);
        singerMapper.updateById(updated);
        indexService.syncArtist(singerMapper.selectById(singer.getId()));
        return singerMapper.selectById(singer.getId());
    }

    /** 发布新歌（CRE-02）：歌手只能以自己的身份创建草稿，提交审核后由管理员审核发布 */
    public MusicSong createSong(Long userId, SongSaveRequest request) {
        SingerInfo singer = requireSinger(userId);
        // 每日发布上限（SRS CRE-02）：同一歌手当日最多创建 20 首
        long todayCount = songMapper.selectCount(new LambdaQueryWrapper<MusicSong>()
                .eq(MusicSong::getArtistId, singer.getId())
                .ge(MusicSong::getCreateTime, LocalDateTime.now().toLocalDate().atStartOfDay()));
        if (todayCount >= MAX_DAILY_SONGS) {
            throw new BizException("今日发布数量已达上限（" + MAX_DAILY_SONGS + " 首），请明天再试");
        }
        request.setArtistId(singer.getId());
        // artistName 由歌手资料决定，避免前端伪造
        MusicSong song = catalogAdminService.create(request);
        log.info("[创作者中心] 歌手 {} 创建歌曲草稿 id={} title={}", singer.getName(), song.getId(), song.getTitle());
        return song;
    }

    /** 编辑自己的歌曲（任何修改都会回到草稿态，需重新提交审核）；冻结作品不可编辑（SRS CRE-03） */
    public MusicSong updateSong(Long userId, Long songId, SongSaveRequest request) {
        SingerInfo singer = requireSinger(userId);
        MusicSong song = requireMySong(singer, songId);
        ensureNotFrozen(song);
        request.setArtistId(singer.getId());
        return catalogAdminService.update(song.getId(), request);
    }

    /**
     * 提交审核。
     *
     * <p>提交后先做音频可用性校验，再立即自动调用 AI 审核并落库：平台只保留审核记录与结果，不做二次人工操作。</p>
     * <ul>
     *   <li>音频文件不存在 / 损坏 / 编码不支持：直接打回并通知音乐人重新上传，不进入 AI 审核；</li>
     *   <li>{@code SAFE}：自动通过并发布上线（进入曲库与搜索）；</li>
     *   <li>{@code VIOLATION}：自动打回，并把违规原因通知给音乐人；</li>
     *   <li>{@code SUSPECT} / {@code SKIPPED} / AI 不可用：保持待审核，由管理员人工复核。</li>
     * </ul>
     */
    public MusicSong submitSong(Long userId, Long songId) {
        SingerInfo singer = requireSinger(userId);
        MusicSong song = requireMySong(singer, songId);
        ensureNotFrozen(song);
        MusicSong submitted = catalogAdminService.submit(song.getId());
        AudioFileValidator.Probe audio = audioFileValidator.probe(song.getAudioUrl());
        if (!audio.playable()) {
            String detail = StringUtils.hasText(audio.reason()) ? audio.reason() : "音频文件为空或格式不支持";
            String reason = "音频文件无法正常播放（" + detail + "）";
            try {
                MusicSong rejected = catalogAdminService.autoReject(song.getId(),
                        truncate(reason + "，请重新上传", 255));
                notifyRejected(userId, song, reason, null);
                log.info("[创作者中心] 歌曲 id={} title={} 音频不可用，已自动打回：{}",
                        song.getId(), song.getTitle(), detail);
                return rejected;
            } catch (Exception e) {
                log.warn("[创作者中心] 歌曲 id={} 音频不可用自动打回失败，转人工审核：{}",
                        song.getId(), e.getMessage());
                return songMapper.selectById(song.getId());
            }
        }
        AiAuditClient.Audit audit = aiAuditClient.audit(song.getAudioUrl(), song.getTitle(),
                indexService.findLyric(song.getId()));
        if (audit == null) {
            log.warn("[创作者中心] 歌曲 id={} 自动审核未返回结果，转人工审核", song.getId());
            return submitted;
        }
        songAiAuditService.record(song.getId(), audit);
        String level = audit.level() == null ? "" : audit.level().trim().toUpperCase(Locale.ROOT);
        try {
            if (AI_SAFE.equals(level)) {
                MusicSong published = catalogAdminService.autoApprove(song.getId());
                log.info("[创作者中心] 歌曲 id={} title={} AI 审核通过，已自动发布上线",
                        song.getId(), song.getTitle());
                return published;
            }
            if (AI_VIOLATION.equals(level)) {
                String reason = StringUtils.hasText(audit.reason()) ? audit.reason().trim() : "内容涉嫌违规";
                String remark = truncate("AI 审核未通过：" + reason, 255);
                MusicSong rejected = catalogAdminService.autoReject(song.getId(), remark);
                notifyRejected(userId, song, reason, audit.hitWord());
                log.info("[创作者中心] 歌曲 id={} title={} AI 审核违规，已自动打回：{}",
                        song.getId(), song.getTitle(), reason);
                return rejected;
            }
        } catch (Exception e) {
            // 自动处置失败时保留待审核状态，不能让音乐人的提交整体失败
            log.warn("[创作者中心] 歌曲 id={} AI 自动处置失败，转人工审核：{}", song.getId(), e.getMessage());
            return songMapper.selectById(song.getId());
        }
        log.info("[创作者中心] 歌曲 id={} AI 审核结果 {}，转人工审核", song.getId(), level);
        return submitted;
    }

    /** 把审核未通过的原因推送给音乐人（通知失败不影响提交结果） */
    private void notifyRejected(Long userId, MusicSong song, String reason, String hitWord) {
        try {
            String content = "你的作品《" + song.getTitle() + "》未通过审核：" + reason
                    + (StringUtils.hasText(hitWord) && !reason.contains(hitWord)
                        ? "（命中敏感词：" + hitWord + "）" : "")
                    + "。请修改歌词或音频后重新提交审核。";
            NotificationInternalRequest request = new NotificationInternalRequest();
            request.setReceiverIds(List.of(userId));
            request.setReceiverRole("USER");
            request.setType("system");
            request.setCategory("system");
            request.setTitle("作品审核未通过");
            request.setContent(truncate(content, 500));
            request.setSongId(song.getId());
            var result = notificationClient.createBatch(request);
            if (result != null && result.getCode() != 200) {
                log.warn("[创作者中心] 歌曲 id={} 驳回通知发送失败：{}", song.getId(), result.getMessage());
            }
        } catch (Exception e) {
            log.warn("[创作者中心] 歌曲 id={} 驳回通知发送失败：{}", song.getId(), e.getMessage());
        }
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max - 1) + "…";
    }

    /** 删除自己的作品（CRE-03）：只能删自己名下，已发布的作品会同步从曲库与检索中移除 */
    @Transactional(rollbackFor = Exception.class)
    public void deleteSong(Long userId, Long songId) {
        SingerInfo singer = requireSinger(userId);
        MusicSong song = requireMySong(singer, songId);
        ensureNotFrozen(song);
        catalogAdminService.delete(song.getId());
        log.info("[创作者中心] 歌手 {}（id={}）删除作品 id={} title={}",
                singer.getName(), singer.getId(), song.getId(), song.getTitle());
    }

    /** 创作者自行下架（CRE-03）：只下架已发布作品，保留审核通过状态，可再次上架 */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong offlineSong(Long userId, Long songId) {
        SingerInfo singer = requireSinger(userId);
        MusicSong song = requireMySong(singer, songId);
        ensureNotFrozen(song);
        if (!PUBLISH_PUBLISHED.equals(song.getPublishStatus())) {
            throw new BizException("只有已发布的作品可以下架");
        }
        MusicSong updated = catalogAdminService.unpublish(song.getId(), "创作者自行下架");
        log.info("[创作者中心] 歌手 {}（id={}）下架作品 id={} title={}",
                singer.getName(), singer.getId(), song.getId(), song.getTitle());
        return updated;
    }

    /** 创作者重新上架（CRE-03）：仅审核通过且已下架的作品可重新上架 */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong onlineSong(Long userId, Long songId) {
        SingerInfo singer = requireSinger(userId);
        MusicSong song = requireMySong(singer, songId);
        ensureNotFrozen(song);
        if (PUBLISH_PUBLISHED.equals(song.getPublishStatus())) {
            throw new BizException("作品已经是发布状态");
        }
        if (!REVIEW_APPROVED.equals(song.getReviewStatus())) {
            throw new BizException("审核通过后才能上架");
        }
        MusicSong published = catalogAdminService.publish(song.getId());
        log.info("[创作者中心] 歌手 {}（id={}）重新上架作品 id={} title={}",
                singer.getName(), singer.getId(), song.getId(), song.getTitle());
        return published;
    }

    // ---------------------------------------------------------------- 私有方法

    /** 近 N 天播放趋势（SRS CRE-01）：读取按歌手 + 日期累加的有效播放计数 */
    private List<Map<String, Object>> playTrend(Long singerId, int days) {
        List<Map<String, Object>> trend = new ArrayList<>();
        java.time.LocalDate today = java.time.LocalDate.now();
        for (int i = days - 1; i >= 0; i--) {
            java.time.LocalDate date = today.minusDays(i);
            long plays = 0;
            try {
                String raw = redis.opsForValue().get(RedisKeys.creatorPlayDay(singerId, date.toString()));
                if (raw != null && !raw.isBlank()) {
                    plays = Long.parseLong(raw.trim());
                }
            } catch (Exception e) {
                log.warn("[创作者看板] 读取 {} 播放趋势失败：{}", date, e.getMessage());
            }
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", date.toString());
            point.put("plays", plays);
            trend.add(point);
        }
        return trend;
    }

    private List<MusicSong> songsOf(Long singerId) {
        return songMapper.selectList(new LambdaQueryWrapper<MusicSong>()
                .eq(MusicSong::getArtistId, singerId)
                .orderByDesc(MusicSong::getUpdateTime)
                .orderByDesc(MusicSong::getId));
    }

    private MusicSong requireMySong(SingerInfo singer, Long songId) {
        MusicSong song = songMapper.selectById(songId);
        if (song == null) {
            throw BizException.of(ErrorCode.SONG_NOT_FOUND);
        }
        if (!singer.getId().equals(song.getArtistId())) {
            throw new BizException("只能管理自己名下的歌曲");
        }
        return song;
    }

    /** 平台冻结的作品不可编辑 / 提交 / 上下架 / 删除（SRS CRE-03 / ADM-02） */
    private void ensureNotFrozen(MusicSong song) {
        if (song.getFreezeStatus() != null && song.getFreezeStatus() == 1) {
            String reason = StringUtils.hasText(song.getFreezeReason())
                    ? "：" + song.getFreezeReason() : "";
            throw new BizException("该作品已被平台冻结，暂时无法编辑或操作" + reason);
        }
    }

    private SingerInfo buildSinger(SingerInfo existing, Long userId, CreatorProfileRequest request) {
        String name = request.getName().trim();
        Long duplicate = singerMapper.selectCount(new LambdaQueryWrapper<SingerInfo>()
                .eq(SingerInfo::getName, name)
                .ne(existing != null, SingerInfo::getId, existing == null ? null : existing.getId()));
        if (duplicate != null && duplicate > 0) {
            throw BizException.of(ErrorCode.SINGER_NAME_DUPLICATE);
        }
        SingerInfo singer = existing == null ? new SingerInfo() : existing;
        singer.setUserId(userId);
        singer.setName(name);
        singer.setRegion(trimToNull(request.getRegion()));
        singer.setGenre(trimToNull(request.getGenre()));
        singer.setBio(trimToNull(request.getBio()));
        singer.setAvatarUrl(trimToNull(request.getAvatarUrl()));
        singer.setCoverUrl(trimToNull(request.getCoverUrl()));
        singer.setPinyin(trimToNull(request.getPinyin()));
        singer.setInitials(trimToNull(request.getInitials()));
        if (existing == null) {
            singer.setStatus("ENABLED");
            singer.setFollowerCount(0L);
            singer.setSongCount(0);
            singer.setAlbumCount(0);
        }
        return singer;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /** 供后台审核时判断某歌手是否绑定用户（异步通知创作者等场景预留） */
    public Long userIdOfSinger(Long singerId) {
        SingerInfo singer = singerMapper.selectById(singerId);
        return singer == null ? null : singer.getUserId();
    }

    /** 当前登录用户ID（controller 用，避免 controller 直接依赖 UserContext） */
    public Long currentUserId() {
        return UserContext.requireUserId();
    }
}
