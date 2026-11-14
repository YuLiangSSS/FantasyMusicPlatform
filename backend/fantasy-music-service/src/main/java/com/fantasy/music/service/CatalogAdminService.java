package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.AlbumSaveRequest;
import com.fantasy.music.dto.CategorySaveRequest;
import com.fantasy.music.dto.SingerSaveRequest;
import com.fantasy.music.dto.SongAdminVO;
import com.fantasy.music.dto.SongSaveRequest;
import com.fantasy.music.entity.MusicAlbum;
import com.fantasy.music.entity.MusicCategory;
import com.fantasy.music.dto.AdminSongVO;
import com.fantasy.music.entity.MusicLyric;
import com.fantasy.music.entity.SongAiAudit;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.MusicSongAudit;
import com.fantasy.music.entity.MusicSongTag;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.mapper.MusicAlbumMapper;
import com.fantasy.music.mapper.MusicCategoryMapper;
import com.fantasy.music.mapper.MusicLyricMapper;
import com.fantasy.music.mapper.MusicSongAuditMapper;
import com.fantasy.music.mapper.MusicSongMapper;
import com.fantasy.music.mapper.MusicSongTagMapper;
import com.fantasy.music.mapper.SingerInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 曲库后台维护（SVC-02）：歌曲/专辑/歌手/歌词/标签/曲风分类 + 审核与发布状态机 + 索引同步。
 *
 * <p>设计约定：</p>
 * <ul>
 *   <li>MySQL 是后台维护的事实来源；只有「已发布」的歌曲才会写进 Redis 读模型。</li>
 *   <li>状态机：DRAFT/REJECTED --提交--> PENDING --通过--> APPROVED --发布--> PUBLISHED --下架--> UNPUBLISHED。</li>
 *   <li>已发布歌曲被编辑时会自动下架并回到草稿（需要重新审核发布），避免线上内容被悄悄改掉。</li>
 *   <li>每次状态变化都写一条 {@code music_song_audit} 审计记录（需求里挂在 admin-service 的审核记录）。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogAdminService {

    /** 曲目级别（SRS song_level）：0 免费 / 1 会员 / 2 超级会员 / 3 收费单曲 */
    private static final int LEVEL_FREE = 0;
    private static final int LEVEL_VIP = 1;
    private static final int LEVEL_SUPER_VIP = 2;
    private static final int LEVEL_PAID = 3;

    public static final String REVIEW_DRAFT = "DRAFT";
    public static final String REVIEW_PENDING = "PENDING";
    public static final String REVIEW_APPROVED = "APPROVED";
    public static final String REVIEW_REJECTED = "REJECTED";

    public static final String PUBLISH_DRAFT = "DRAFT";
    public static final String PUBLISH_PUBLISHED = "PUBLISHED";
    public static final String PUBLISH_UNPUBLISHED = "UNPUBLISHED";

    private static final int MAX_TAGS = 10;
    private static final int MAX_TAG_LENGTH = 20;

    private final MusicSongMapper songMapper;
    private final MusicAlbumMapper albumMapper;
    private final MusicCategoryMapper categoryMapper;
    private final MusicLyricMapper lyricMapper;
    private final SongAiAuditService songAiAuditService;
    private final MusicSongTagMapper tagMapper;
    private final SingerInfoMapper singerMapper;
    private final MusicSongAuditMapper auditMapper;
    private final CatalogIndexService indexService;
    private final AudioFileValidator audioFileValidator;

    // ================================================================ 歌曲

    public PageResult<AdminSongVO> pageSongs(String keyword, String reviewStatus, String publishStatus,
                                             int page, int size) {
        Page<MusicSong> pageParam = new Page<>(Math.max(page, 1), Math.max(Math.min(size, 100), 1));
        LambdaQueryWrapper<MusicSong> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(MusicSong::getTitle, kw)
                    .or().like(MusicSong::getArtistName, kw)
                    .or().like(MusicSong::getPinyin, kw)
                    .or().like(MusicSong::getInitials, kw));
        }
        if (StringUtils.hasText(reviewStatus)) {
            wrapper.eq(MusicSong::getReviewStatus, reviewStatus.trim().toUpperCase());
        }
        if (StringUtils.hasText(publishStatus)) {
            wrapper.eq(MusicSong::getPublishStatus, publishStatus.trim().toUpperCase());
        }
        wrapper.orderByDesc(MusicSong::getUpdateTime).orderByDesc(MusicSong::getId);
        Page<MusicSong> result = songMapper.selectPage(pageParam, wrapper);
        Map<Long, SongAiAudit> latest = songAiAuditService.latestOf(
                result.getRecords().stream().map(MusicSong::getId).toList());
        List<AdminSongVO> rows = new ArrayList<>();
        for (MusicSong song : result.getRecords()) {
            AdminSongVO vo = new AdminSongVO();
            BeanUtils.copyProperties(song, vo);
            SongAiAudit audit = latest.get(song.getId());
            if (audit != null) {
                vo.setAiAuditId(audit.getId());
                vo.setAiAuditLevel(audit.getLevel());
                vo.setAiAuditReason(audit.getReason());
                vo.setAiAuditTime(audit.getCreateTime());
            }
            rows.add(vo);
        }
        return PageResult.of(rows, result.getTotal(), pageParam.getCurrent(), pageParam.getSize());
    }

    public SongAdminVO detail(Long id) {
        MusicSong song = requireSong(id);
        SongAdminVO vo = new SongAdminVO();
        vo.setSong(song);
        vo.setTags(indexService.tagsOf(id));
        vo.setLyric(indexService.findLyric(id));
        vo.setAiAudits(songAiAuditService.bySong(id));
        return vo;
    }

    @Transactional(rollbackFor = Exception.class)
    public MusicSong create(SongSaveRequest request) {
        MusicSong song = new MusicSong();
        apply(song, request);
        song.setReviewStatus(REVIEW_DRAFT);
        song.setPublishStatus(PUBLISH_DRAFT);
        song.setPlayCount(0L);
        song.setFavoriteCount(0L);
        song.setCreateBy(UserContext.getUserId());
        song.setUpdateBy(UserContext.getUserId());
        songMapper.insert(song);

        saveTags(song.getId(), request.getTags());
        saveLyric(song.getId(), request.getLyric());
        song.setHasLyric(indexService.findLyric(song.getId()) != null);
        songMapper.updateById(song);

        audit(song.getId(), "EDIT", null, REVIEW_DRAFT, null, PUBLISH_DRAFT, "新建歌曲草稿");
        log.info("[曲库后台] 新建歌曲 id={} title={} operator={}", song.getId(), song.getTitle(), UserContext.getUsername());
        return song;
    }

    @Transactional(rollbackFor = Exception.class)
    public MusicSong update(Long id, SongSaveRequest request) {
        MusicSong song = requireSong(id);
        if (isFrozen(song)) {
            throw new BizException("歌曲已冻结，请先解冻后再编辑");
        }
        String fromReview = song.getReviewStatus();
        String fromPublish = song.getPublishStatus();
        boolean wasPublished = PUBLISH_PUBLISHED.equals(fromPublish);

        apply(song, request);
        // 已发布内容被改动：先下架，回到草稿重新走审核，避免线上内容被静默替换
        // 注意：Redis 不参与数据库事务，删索引必须等数据库提交成功后再做，
        // 否则数据库回滚后歌曲仍标记「已发布」，但前台已经搜不到（真实踩过的坑）。
        if (wasPublished) {
            String genre = song.getGenre();
            runAfterCommit(() -> indexService.removeSong(id, genre));
            song.setPublishStatus(PUBLISH_DRAFT);
        }
        if (REVIEW_APPROVED.equals(fromReview) || wasPublished) {
            song.setReviewStatus(REVIEW_DRAFT);
        }
        song.setUpdateBy(UserContext.getUserId());
        songMapper.updateById(song);

        saveTags(id, request.getTags());
        saveLyric(id, request.getLyric());
        song.setHasLyric(indexService.findLyric(id) != null);
        songMapper.updateById(song);

        audit(id, "EDIT", fromReview, song.getReviewStatus(), fromPublish, song.getPublishStatus(),
                wasPublished ? "已发布内容变更，自动下架并重新审核" : "编辑歌曲线索");
        return song;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        MusicSong song = requireSong(id);
        if (PUBLISH_PUBLISHED.equals(song.getPublishStatus())) {
            String genre = song.getGenre();
            runAfterCommit(() -> indexService.removeSong(id, genre));
        }
        tagMapper.delete(new LambdaQueryWrapper<MusicSongTag>().eq(MusicSongTag::getSongId, id));
        lyricMapper.delete(new LambdaQueryWrapper<MusicLyric>().eq(MusicLyric::getSongId, id));
        songAiAuditService.deleteBySong(id);
        songMapper.deleteById(id);
        audit(id, "DELETE", song.getReviewStatus(), null, song.getPublishStatus(), null, "删除歌曲");
        log.info("[曲库后台] 删除歌曲 id={} operator={}", id, UserContext.getUsername());
    }

    /** 提交审核：草稿/已驳回 → 待审核 */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong submit(Long id) {
        MusicSong song = requireSong(id);
        if (!REVIEW_DRAFT.equals(song.getReviewStatus()) && !REVIEW_REJECTED.equals(song.getReviewStatus())) {
            throw BizException.of(ErrorCode.SONG_STATUS_INVALID);
        }
        String from = song.getReviewStatus();
        song.setReviewStatus(REVIEW_PENDING);
        song.setUpdateBy(UserContext.getUserId());
        songMapper.updateById(song);
        audit(id, "SUBMIT", from, REVIEW_PENDING, song.getPublishStatus(), song.getPublishStatus(), "提交审核");
        return song;
    }

    /** 管理员审核通过：待审核 → 已通过，并直接发布上线（审核通过即进入曲库与搜索） */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong approve(Long id, String remark) {
        return approve(id, remark, UserContext.getUserId(), UserContext.getUsername());
    }

    /**
     * AI 自动审核通过：无需管理员二次操作，直接发布上线。
     * <p>审核日志的操作人记为「AI 自动审核」，方便后台区分人工与自动审核。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong autoApprove(Long id) {
        return approve(id, "AI 自动审核通过，已自动发布上线", null, "AI 自动审核");
    }

    @Transactional(rollbackFor = Exception.class)
    public MusicSong approve(Long id, String remark, Long operatorId, String operatorName) {
        MusicSong song = requireSong(id);
        if (!REVIEW_PENDING.equals(song.getReviewStatus())) {
            throw BizException.of(ErrorCode.SONG_STATUS_INVALID);
        }
        AudioFileValidator.Probe audio = audioFileValidator.probe(song.getAudioUrl());
        if (!audio.playable()) {
            throw new BizException("音频文件无法正常播放，不能通过审核：" + audio.reason());
        }
        String fromPublish = song.getPublishStatus();
        song.setReviewStatus(REVIEW_APPROVED);
        song.setPublishStatus(PUBLISH_PUBLISHED);
        song.setAuditRemark(remark);
        song.setUpdateBy(operatorId);
        songMapper.updateById(song);
        // 审核通过即发布：事务提交后再写 Redis 读模型，失败也能靠后台「重建索引」补齐
        MusicSong published = song;
        runAfterCommit(() -> indexService.syncSong(published));
        audit(id, "APPROVE", REVIEW_PENDING, REVIEW_APPROVED, fromPublish, PUBLISH_PUBLISHED,
                StringUtils.hasText(remark) ? remark : "审核通过并发布上线", operatorId, operatorName);
        return song;
    }

    /** 管理员审核驳回：待审核 → 已驳回（必须填理由） */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong reject(Long id, String remark) {
        return reject(id, remark, UserContext.getUserId(), UserContext.getUsername());
    }

    /** AI 自动审核驳回：命中违规内容时直接打回，由创作者修改后重新提交 */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong autoReject(Long id, String remark) {
        return reject(id, remark, null, "AI 自动审核");
    }

    @Transactional(rollbackFor = Exception.class)
    public MusicSong reject(Long id, String remark, Long operatorId, String operatorName) {
        MusicSong song = requireSong(id);
        if (!REVIEW_PENDING.equals(song.getReviewStatus())) {
            throw BizException.of(ErrorCode.SONG_STATUS_INVALID);
        }
        if (!StringUtils.hasText(remark)) {
            throw BizException.of(ErrorCode.BAD_REQUEST);
        }
        song.setReviewStatus(REVIEW_REJECTED);
        song.setAuditRemark(remark.trim());
        song.setUpdateBy(operatorId);
        songMapper.updateById(song);
        audit(id, "REJECT", REVIEW_PENDING, REVIEW_REJECTED, song.getPublishStatus(), song.getPublishStatus(),
                remark, operatorId, operatorName);
        return song;
    }

    /** 发布：必须已通过审核，并把读模型写进 Redis */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong publish(Long id) {
        MusicSong song = requireSong(id);
        if (isFrozen(song)) {
            throw new BizException("歌曲已冻结，不能发布，请先解冻");
        }
        if (!REVIEW_APPROVED.equals(song.getReviewStatus())) {
            throw BizException.of(ErrorCode.SONG_NOT_APPROVED);
        }
        if (PUBLISH_PUBLISHED.equals(song.getPublishStatus())) {
            throw BizException.of(ErrorCode.SONG_STATUS_INVALID);
        }
        AudioFileValidator.Probe audio = audioFileValidator.probe(song.getAudioUrl());
        if (!audio.playable()) {
            throw new BizException("音频文件无法正常播放，不能发布：" + audio.reason());
        }
        String from = song.getPublishStatus();
        song.setPublishStatus(PUBLISH_PUBLISHED);
        song.setUpdateBy(UserContext.getUserId());
        songMapper.updateById(song);
        // 提交成功后再写读模型，避免数据库回滚后 Redis 里多出一首"幽灵歌"
        MusicSong published = song;
        runAfterCommit(() -> indexService.syncSong(published));
        audit(id, "PUBLISH", song.getReviewStatus(), song.getReviewStatus(), from, PUBLISH_PUBLISHED, "发布上线");
        return song;
    }

    /** 下架：从 Redis 读模型移除 */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong unpublish(Long id, String remark) {
        MusicSong song = requireSong(id);
        if (!PUBLISH_PUBLISHED.equals(song.getPublishStatus())) {
            throw BizException.of(ErrorCode.SONG_STATUS_INVALID);
        }
        song.setPublishStatus(PUBLISH_UNPUBLISHED);
        song.setUpdateBy(UserContext.getUserId());
        songMapper.updateById(song);
        String genre = song.getGenre();
        runAfterCommit(() -> indexService.removeSong(id, genre));
        audit(id, "UNPUBLISH", song.getReviewStatus(), song.getReviewStatus(), PUBLISH_PUBLISHED, PUBLISH_UNPUBLISHED,
                StringUtils.hasText(remark) ? remark : "下架");
        return song;
    }

    /** 冻结歌曲（SRS ADM-02）：从曲库与检索移除，冻结记录写入审核流水；冻结后不可编辑/发布 */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong freeze(Long id, String reason) {
        MusicSong song = requireSong(id);
        if (isFrozen(song)) {
            throw new BizException("该歌曲已处于冻结状态");
        }
        String remark = StringUtils.hasText(reason) ? reason.trim() : "违规内容";
        if (remark.length() > 200) {
            remark = remark.substring(0, 200);
        }
        MusicSong update = new MusicSong();
        update.setId(id);
        update.setFreezeStatus(1);
        update.setFreezeReason(remark);
        update.setFreezeTime(LocalDateTime.now());
        update.setFreezeBy(UserContext.getUserId());
        songMapper.updateById(update);
        MusicSong frozen = songMapper.selectById(id);
        String genre = frozen.getGenre();
        runAfterCommit(() -> indexService.removeSong(id, genre));
        audit(id, "FREEZE", frozen.getReviewStatus(), frozen.getReviewStatus(),
                frozen.getPublishStatus(), frozen.getPublishStatus(), "冻结歌曲：" + remark);
        log.info("[曲库后台] 冻结歌曲 id={} title={} 原因={}", id, frozen.getTitle(), remark);
        return frozen;
    }

    /** 解冻歌曲（SRS ADM-02）：恢复后若仍为已发布状态，重新写入曲库读模型 */
    @Transactional(rollbackFor = Exception.class)
    public MusicSong unfreeze(Long id) {
        MusicSong song = requireSong(id);
        if (!isFrozen(song)) {
            throw new BizException("该歌曲未被冻结");
        }
        MusicSong update = new MusicSong();
        update.setId(id);
        update.setFreezeStatus(0);
        update.setFreezeReason(null);
        update.setFreezeTime(null);
        update.setFreezeBy(null);
        songMapper.updateById(update);
        MusicSong restored = songMapper.selectById(id);
        if (PUBLISH_PUBLISHED.equals(restored.getPublishStatus())) {
            runAfterCommit(() -> indexService.syncSong(restored));
        }
        audit(id, "UNFREEZE", restored.getReviewStatus(), restored.getReviewStatus(),
                restored.getPublishStatus(), restored.getPublishStatus(), "解冻歌曲");
        log.info("[曲库后台] 解冻歌曲 id={} title={}", id, restored.getTitle());
        return restored;
    }

    private boolean isFrozen(MusicSong song) {
        return song.getFreezeStatus() != null && song.getFreezeStatus() == 1;
    }

    public List<MusicSongAudit> audits(Long songId) {
        requireSong(songId);
        return auditMapper.selectList(new LambdaQueryWrapper<MusicSongAudit>()
                .eq(MusicSongAudit::getSongId, songId)
                .orderByDesc(MusicSongAudit::getId));
    }

    // ================================================================ 标签

    public List<String> songTags(Long songId) {
        return indexService.tagsOf(songId);
    }

    /** 标签库：按使用次数倒序列出全部标签 */
    public List<String> allTags() {
        List<MusicSongTag> rows = tagMapper.selectList(new LambdaQueryWrapper<>());
        Set<String> names = new LinkedHashSet<>();
        for (MusicSongTag row : rows) {
            if (StringUtils.hasText(row.getTagName())) {
                names.add(row.getTagName());
            }
        }
        List<String> sorted = new ArrayList<>(names);
        sorted.sort(String::compareTo);
        return sorted;
    }

    /** 覆盖式设置歌曲标签；已发布的歌曲会同步更新 Redis 里的 SongVO.tags */
    @Transactional(rollbackFor = Exception.class)
    public List<String> setTags(Long songId, List<String> tags) {
        MusicSong song = requireSong(songId);
        saveTags(songId, tags);
        song.setHasLyric(indexService.findLyric(songId) != null);
        songMapper.updateById(song);
        if (PUBLISH_PUBLISHED.equals(song.getPublishStatus())) {
            MusicSong published = song;
            runAfterCommit(() -> indexService.syncSong(published));
        }
        audit(songId, "EDIT", song.getReviewStatus(), song.getReviewStatus(),
                song.getPublishStatus(), song.getPublishStatus(), "更新标签");
        return indexService.tagsOf(songId);
    }

    public List<MusicSong> songsByTag(String tag, int limit) {
        if (!StringUtils.hasText(tag)) {
            throw BizException.of(ErrorCode.BAD_REQUEST);
        }
        List<Long> songIds = tagMapper.selectList(new LambdaQueryWrapper<MusicSongTag>()
                        .eq(MusicSongTag::getTagName, tag.trim()))
                .stream().map(MusicSongTag::getSongId).distinct().toList();
        if (songIds.isEmpty()) {
            return List.of();
        }
        return songMapper.selectList(new LambdaQueryWrapper<MusicSong>()
                .in(MusicSong::getId, songIds)
                .eq(MusicSong::getPublishStatus, PUBLISH_PUBLISHED)
                .orderByDesc(MusicSong::getPlayCount)
                .last("limit " + Math.max(Math.min(limit, 200), 1)));
    }

    // ================================================================ 曲风分类

    public List<MusicCategory> categories() {
        return categoryMapper.selectList(new LambdaQueryWrapper<MusicCategory>()
                .orderByAsc(MusicCategory::getLevel)
                .orderByAsc(MusicCategory::getSortNo)
                .orderByAsc(MusicCategory::getId));
    }

    @Transactional(rollbackFor = Exception.class)
    public MusicCategory saveCategory(Long id, CategorySaveRequest request) {
        String name = request.getName().trim();
        Long parentId = request.getParentId();
        Long duplicate = categoryMapper.selectCount(new LambdaQueryWrapper<MusicCategory>()
                .eq(MusicCategory::getName, name)
                .eq(parentId != null, MusicCategory::getParentId, parentId)
                .isNull(parentId == null, MusicCategory::getParentId)
                .ne(id != null, MusicCategory::getId, id));
        if (duplicate != null && duplicate > 0) {
            throw BizException.of(ErrorCode.CATEGORY_NAME_DUPLICATE);
        }

        MusicCategory category = id == null ? new MusicCategory() : categoryMapper.selectById(id);
        if (category == null) {
            throw BizException.of(ErrorCode.CATEGORY_NOT_FOUND);
        }
        int level = 1;
        if (parentId != null) {
            MusicCategory parent = categoryMapper.selectById(parentId);
            if (parent == null) {
                throw BizException.of(ErrorCode.CATEGORY_NOT_FOUND);
            }
            if (parent.getId().equals(id)) {
                throw BizException.of(ErrorCode.BAD_REQUEST);
            }
            level = (parent.getLevel() == null ? 1 : parent.getLevel()) + 1;
        }
        category.setName(name);
        category.setParentId(parentId);
        category.setLevel(level);
        category.setSortNo(request.getSortNo() == null ? 0 : request.getSortNo());
        category.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus() : "ENABLED");
        if (id == null) {
            categoryMapper.insert(category);
        } else {
            categoryMapper.updateById(category);
        }
        return category;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteCategory(Long id) {
        MusicCategory category = categoryMapper.selectById(id);
        if (category == null) {
            throw BizException.of(ErrorCode.CATEGORY_NOT_FOUND);
        }
        Long children = categoryMapper.selectCount(new LambdaQueryWrapper<MusicCategory>()
                .eq(MusicCategory::getParentId, id));
        if (children != null && children > 0) {
            throw BizException.of(ErrorCode.CATEGORY_HAS_CHILDREN);
        }
        Long used = songMapper.selectCount(new LambdaQueryWrapper<MusicSong>().eq(MusicSong::getCategoryId, id));
        if (used != null && used > 0) {
            throw BizException.of(ErrorCode.BAD_REQUEST);
        }
        categoryMapper.deleteById(id);
    }

    // ================================================================ 歌手

    public List<SingerInfo> singers(String keyword) {
        LambdaQueryWrapper<SingerInfo> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SingerInfo::getName, kw)
                    .or().like(SingerInfo::getPinyin, kw)
                    .or().like(SingerInfo::getInitials, kw));
        }
        wrapper.orderByDesc(SingerInfo::getId);
        return singerMapper.selectList(wrapper);
    }

    @Transactional(rollbackFor = Exception.class)
    public SingerInfo saveSinger(Long id, SingerSaveRequest request) {
        String name = request.getName().trim();
        Long duplicate = singerMapper.selectCount(new LambdaQueryWrapper<SingerInfo>()
                .eq(SingerInfo::getName, name)
                .ne(id != null, SingerInfo::getId, id));
        if (duplicate != null && duplicate > 0) {
            throw BizException.of(ErrorCode.SINGER_NAME_DUPLICATE);
        }
        SingerInfo singer = id == null ? new SingerInfo() : singerMapper.selectById(id);
        if (singer == null) {
            throw BizException.of(ErrorCode.ARTIST_NOT_FOUND);
        }
        singer.setName(name);
        singer.setAvatarUrl(request.getAvatarUrl());
        singer.setCoverUrl(request.getCoverUrl());
        singer.setBio(request.getBio());
        singer.setGenre(request.getGenre());
        singer.setRegion(request.getRegion());
        singer.setPinyin(request.getPinyin());
        singer.setInitials(request.getInitials());
        singer.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus() : "ENABLED");
        if (id == null) {
            singer.setFollowerCount(0L);
            singer.setSongCount(0);
            singer.setAlbumCount(0);
            singerMapper.insert(singer);
        } else {
            singerMapper.updateById(singer);
        }
        indexService.syncArtist(singer);
        return singer;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSinger(Long id) {
        SingerInfo singer = singerMapper.selectById(id);
        if (singer == null) {
            throw BizException.of(ErrorCode.ARTIST_NOT_FOUND);
        }
        Long used = songMapper.selectCount(new LambdaQueryWrapper<MusicSong>().eq(MusicSong::getArtistId, id));
        if (used != null && used > 0) {
            throw new BizException("该歌手名下还有 " + used + " 首歌曲，请先转移或删除这些歌曲再删除歌手");
        }
        singerMapper.deleteById(id);
        // 同步清掉 Redis 里的歌手详情/索引，否则前台还能按旧 id 打开已删除歌手
        indexService.removeArtist(id);
    }

    // ================================================================ 专辑

    public List<MusicAlbum> albums(String keyword) {
        LambdaQueryWrapper<MusicAlbum> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            wrapper.like(MusicAlbum::getName, keyword.trim());
        }
        wrapper.orderByDesc(MusicAlbum::getId);
        return albumMapper.selectList(wrapper);
    }

    @Transactional(rollbackFor = Exception.class)
    public MusicAlbum saveAlbum(Long id, AlbumSaveRequest request) {
        MusicAlbum album = id == null ? new MusicAlbum() : albumMapper.selectById(id);
        if (album == null) {
            throw BizException.of(ErrorCode.ALBUM_NOT_FOUND);
        }
        album.setName(request.getName().trim());
        album.setArtistId(request.getArtistId());
        album.setCoverUrl(request.getCoverUrl());
        album.setReleaseDate(request.getReleaseDate());
        album.setDescription(request.getDescription());
        album.setPublishStatus(StringUtils.hasText(request.getPublishStatus())
                ? request.getPublishStatus() : PUBLISH_DRAFT);
        if (id == null) {
            albumMapper.insert(album);
        } else {
            albumMapper.updateById(album);
        }
        indexService.syncAlbum(album);
        return album;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteAlbum(Long id) {
        MusicAlbum album = albumMapper.selectById(id);
        if (album == null) {
            throw BizException.of(ErrorCode.ALBUM_NOT_FOUND);
        }
        Long used = songMapper.selectCount(new LambdaQueryWrapper<MusicSong>().eq(MusicSong::getAlbumId, id));
        if (used != null && used > 0) {
            throw BizException.of(ErrorCode.BAD_REQUEST);
        }
        albumMapper.deleteById(id);
    }

    // ================================================================ 后台检索

    /** MySQL 维度的曲库检索：关键词 + 标签 + 分类（含子分类），只看已发布 */
    public List<MusicSong> search(String keyword, String tag, Long categoryId, int limit) {
        LambdaQueryWrapper<MusicSong> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(MusicSong::getPublishStatus, PUBLISH_PUBLISHED);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(MusicSong::getTitle, kw)
                    .or().like(MusicSong::getArtistName, kw)
                    .or().like(MusicSong::getAlbumName, kw)
                    .or().like(MusicSong::getPinyin, kw)
                    .or().like(MusicSong::getInitials, kw));
        }
        if (StringUtils.hasText(tag)) {
            List<Long> ids = tagMapper.selectList(new LambdaQueryWrapper<MusicSongTag>()
                            .eq(MusicSongTag::getTagName, tag.trim()))
                    .stream().map(MusicSongTag::getSongId).distinct().toList();
            if (ids.isEmpty()) {
                return List.of();
            }
            wrapper.in(MusicSong::getId, ids);
        }
        if (categoryId != null) {
            List<Long> ids = new ArrayList<>();
            ids.add(categoryId);
            collectCategoryIds(categoryId, ids);
            wrapper.in(MusicSong::getCategoryId, ids);
        }
        wrapper.orderByDesc(MusicSong::getPlayCount).orderByDesc(MusicSong::getId);
        wrapper.last("limit " + Math.max(Math.min(limit, 200), 1));
        return songMapper.selectList(wrapper);
    }

    private void collectCategoryIds(Long parentId, List<Long> collector) {
        List<MusicCategory> children = categoryMapper.selectList(new LambdaQueryWrapper<MusicCategory>()
                .eq(MusicCategory::getParentId, parentId));
        for (MusicCategory child : children) {
            collector.add(child.getId());
            collectCategoryIds(child.getId(), collector);
        }
    }

    // ================================================================ 索引重建 / 审核流水 / 专辑上下架

    /**
     * 按 MySQL 现状重建 Redis 读模型（SVC-02「曲库索引同步」的兜底能力）。
     *
     * <p>场景：Redis 被清空/丢数据后，{@code CatalogSeeder} 只能恢复 catalog.json 里的种子，
     * 后台新增的歌会消失。这里以 MySQL 为准：所有 PUBLISHED 的歌重新写入、所有非发布状态的歌从 Redis 移除，
     * 歌手/专辑资料也一并重写。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> rebuildIndex() {
        List<MusicSong> songs = songMapper.selectList(new LambdaQueryWrapper<>());
        int synced = 0;
        int removed = 0;
        for (MusicSong song : songs) {
            if (isFrozen(song)) {
                indexService.removeSong(song.getId(), song.getGenre());
                removed++;
            } else if (PUBLISH_PUBLISHED.equals(song.getPublishStatus())) {
                indexService.syncSong(song);
                synced++;
            } else {
                indexService.removeSong(song.getId(), song.getGenre());
                removed++;
            }
        }
        int singers = 0;
        for (SingerInfo singer : singerMapper.selectList(new LambdaQueryWrapper<>())) {
            indexService.syncArtist(singer);
            singers++;
        }
        int albums = 0;
        for (MusicAlbum album : albumMapper.selectList(new LambdaQueryWrapper<>())) {
            indexService.syncAlbum(album);
            albums++;
        }
        log.info("[曲库索引] 全量重建完成：同步歌曲 {} 首、移除未发布 {} 首、歌手 {}、专辑 {}",
                synced, removed, singers, albums);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("synced", synced);
        result.put("removed", removed);
        result.put("singers", singers);
        result.put("albums", albums);
        return result;
    }

    /** 全局审核/发布流水（分页），可按动作、歌曲过滤 */
    public PageResult<MusicSongAudit> pageAudits(String action, Long songId, int page, int size) {
        Page<MusicSongAudit> pageParam = new Page<>(Math.max(page, 1), Math.max(Math.min(size, 100), 1));
        LambdaQueryWrapper<MusicSongAudit> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(action)) {
            wrapper.eq(MusicSongAudit::getAction, action.trim().toUpperCase());
        }
        if (songId != null) {
            wrapper.eq(MusicSongAudit::getSongId, songId);
        }
        wrapper.orderByDesc(MusicSongAudit::getId);
        Page<MusicSongAudit> result = auditMapper.selectPage(pageParam, wrapper);
        return PageResult.of(result.getRecords(), result.getTotal(), pageParam.getCurrent(), pageParam.getSize());
    }

    /** 专辑上架：改状态并写回 Redis 专辑资料 */
    @Transactional(rollbackFor = Exception.class)
    public MusicAlbum publishAlbum(Long id) {
        MusicAlbum album = albumMapper.selectById(id);
        if (album == null) {
            throw BizException.of(ErrorCode.ALBUM_NOT_FOUND);
        }
        album.setPublishStatus(PUBLISH_PUBLISHED);
        albumMapper.updateById(album);
        indexService.syncAlbum(album);
        log.info("[曲库后台] 专辑上架 id={} operator={}", id, UserContext.getUsername());
        return album;
    }

    /** 专辑下架：改状态（旗下歌曲各自按发布状态管理，不联动） */
    @Transactional(rollbackFor = Exception.class)
    public MusicAlbum unpublishAlbum(Long id) {
        MusicAlbum album = albumMapper.selectById(id);
        if (album == null) {
            throw BizException.of(ErrorCode.ALBUM_NOT_FOUND);
        }
        album.setPublishStatus(PUBLISH_UNPUBLISHED);
        albumMapper.updateById(album);
        log.info("[曲库后台] 专辑下架 id={} operator={}", id, UserContext.getUsername());
        return album;
    }

    // ================================================================ 内部

    private MusicSong requireSong(Long id) {
        MusicSong song = id == null ? null : songMapper.selectById(id);
        if (song == null) {
            throw BizException.of(ErrorCode.SONG_NOT_FOUND);
        }
        return song;
    }

    private void apply(MusicSong song, SongSaveRequest request) {
        song.setTitle(request.getTitle().trim());
        song.setSubtitle(request.getSubtitle());
        song.setArtistId(request.getArtistId());
        song.setLanguage(StringUtils.hasText(request.getLanguage()) ? request.getLanguage().trim() : null);
        song.setAlbumId(request.getAlbumId());
        song.setCoverUrl(request.getCoverUrl());
        song.setAudioUrl(request.getAudioUrl());
        song.setDuration(request.getDuration() == null ? 0 : request.getDuration());
        song.setReleaseDate(request.getReleaseDate());
        song.setTrackNo(request.getTrackNo() == null ? 1 : request.getTrackNo());
        song.setPinyin(request.getPinyin());
        song.setInitials(request.getInitials());
        if (request.getHasLyric() != null) {
            song.setHasLyric(request.getHasLyric());
        }
        // 曲目级别（SRS song_level）：0 免费 / 1 会员 / 2 超级会员 / 3 收费单曲
        // 兼容旧表单：只传 vipOnly 时按 会员(1) / 免费(0) 处理
        Integer level = request.getSongLevel();
        if (level == null) {
            if (request.getVipOnly() != null) {
                level = request.getVipOnly() ? LEVEL_VIP : LEVEL_FREE;
            } else {
                level = song.getSongLevel() == null ? LEVEL_FREE : song.getSongLevel();
            }
        }
        if (level < LEVEL_FREE || level > LEVEL_PAID) {
            throw new BizException("曲目级别只能是 0（免费）/1（会员）/2（超级会员）/3（收费单曲）");
        }
        long price = request.getPriceCoin() == null ? 0L : request.getPriceCoin();
        if (level == LEVEL_PAID) {
            if (price <= 0) {
                throw new BizException("收费单曲必须设置大于 0 的价格（星币）");
            }
        } else {
            price = 0L;
        }
        song.setSongLevel(level);
        song.setPriceCoin(price);
        song.setVipOnly(level == LEVEL_VIP || level == LEVEL_SUPER_VIP);

        // 每首歌的试听时长（SRS CRE-04）：默认 30 秒，允许 5~300 秒
        Integer trialSeconds = request.getFreeTrialSeconds();
        if (trialSeconds == null) {
            trialSeconds = song.getFreeTrialSeconds() == null ? 30 : song.getFreeTrialSeconds();
        }
        if (trialSeconds < 5 || trialSeconds > 300) {
            throw new BizException("试听时长只能是 5~300 秒");
        }
        song.setFreeTrialSeconds(trialSeconds);

        // 曲风：优先 categoryId（取分类名），否则用请求里的 genre
        Long categoryId = request.getCategoryId();
        if (categoryId != null) {
            MusicCategory category = categoryMapper.selectById(categoryId);
            if (category == null) {
                throw BizException.of(ErrorCode.CATEGORY_NOT_FOUND);
            }
            song.setCategoryId(categoryId);
            song.setGenre(category.getName());
        } else {
            song.setCategoryId(null);
            song.setGenre(StringUtils.hasText(request.getGenre()) ? request.getGenre().trim() : null);
        }

        // 冗余歌手名/专辑名，便于检索与列表展示
        if (request.getArtistId() != null) {
            SingerInfo singer = singerMapper.selectById(request.getArtistId());
            if (singer == null) {
                throw BizException.of(ErrorCode.ARTIST_NOT_FOUND);
            }
            song.setArtistName(singer.getName());
        } else {
            song.setArtistName(null);
        }
        if (request.getAlbumId() != null) {
            MusicAlbum album = albumMapper.selectById(request.getAlbumId());
            if (album == null) {
                throw BizException.of(ErrorCode.ALBUM_NOT_FOUND);
            }
            song.setAlbumName(album.getName());
        } else {
            song.setAlbumName(null);
        }
    }

    private void saveTags(Long songId, List<String> tags) {
        tagMapper.delete(new LambdaQueryWrapper<MusicSongTag>().eq(MusicSongTag::getSongId, songId));
        if (tags == null || tags.isEmpty()) {
            return;
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String raw : tags) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            String tag = raw.trim();
            if (tag.length() > MAX_TAG_LENGTH) {
                throw BizException.of(ErrorCode.BAD_REQUEST);
            }
            distinct.add(tag);
        }
        if (distinct.size() > MAX_TAGS) {
            throw BizException.of(ErrorCode.BAD_REQUEST);
        }
        for (String tag : distinct) {
            MusicSongTag entity = new MusicSongTag();
            entity.setSongId(songId);
            entity.setTagName(tag);
            tagMapper.insert(entity);
        }
    }

    private void saveLyric(Long songId, String lyric) {
        if (lyric == null) {
            return;
        }
        MusicLyric exists = lyricMapper.selectOne(new LambdaQueryWrapper<MusicLyric>()
                .eq(MusicLyric::getSongId, songId)
                .last("limit 1"));
        if (!StringUtils.hasText(lyric)) {
            if (exists != null) {
                lyricMapper.deleteById(exists.getId());
            }
            runAfterCommit(() -> indexService.syncLyric(songId, null));
            return;
        }
        if (exists == null) {
            MusicLyric entity = new MusicLyric();
            entity.setSongId(songId);
            entity.setContent(lyric);
            lyricMapper.insert(entity);
        } else {
            exists.setContent(lyric);
            lyricMapper.updateById(exists);
        }
        runAfterCommit(() -> indexService.syncLyric(songId, lyric));
    }

    private void audit(Long songId, String action, String fromReview, String toReview,
                       String fromPublish, String toPublish, String remark) {
        audit(songId, action, fromReview, toReview, fromPublish, toPublish, remark,
                UserContext.getUserId(), UserContext.getUsername());
    }

    private void audit(Long songId, String action, String fromReview, String toReview,
                       String fromPublish, String toPublish, String remark,
                       Long operatorId, String operatorName) {
        MusicSongAudit log = new MusicSongAudit();
        log.setSongId(songId);
        log.setAction(action);
        log.setFromReviewStatus(fromReview);
        log.setToReviewStatus(toReview);
        log.setFromPublishStatus(fromPublish);
        log.setToPublishStatus(toPublish);
        log.setOperatorId(operatorId);
        log.setOperatorName(operatorName);
        log.setRemark(remark);
        auditMapper.insert(log);
    }

    /**
     * 把 Redis 索引操作推迟到数据库事务提交之后执行。
     *
     * <p>Redis 不参与数据库事务：先写 Redis 再写库时，一旦数据库回滚就会出现
     * 「库里还是已发布、前台已经没歌」或「库里没发布、前台有歌」的不一致。
     * 没有事务上下文（例如启动引导）时直接执行。</p>
     */
    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
