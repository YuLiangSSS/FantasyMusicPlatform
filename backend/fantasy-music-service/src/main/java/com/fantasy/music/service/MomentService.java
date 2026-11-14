package com.fantasy.music.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.PageResult;
import com.fantasy.music.dto.MomentCreateRequest;
import com.fantasy.music.entity.Moment;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.client.LibraryClient;
import com.fantasy.music.mapper.MomentMapper;
import com.fantasy.music.mapper.MusicSongMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 歌手动态（SRS CRE-05）。
 *
 * <p>歌手发布图文动态（最多 9 图、可关联自己的作品），前台歌手主页与动态流展示；
 * 只能删除自己的动态（逻辑删除，status=DELETED）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MomentService {

    private static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String STATUS_DELETED = "DELETED";
    private static final int MAX_IMAGES = 9;

    private final MomentMapper momentMapper;
    private final MusicSongMapper songMapper;
    private final LibraryClient libraryClient;

    /** 发布动态 */
    @Transactional(rollbackFor = Exception.class)
    public Moment publish(SingerInfo singer, Long userId, MomentCreateRequest request) {
        String content = request.getContent() == null ? "" : request.getContent().trim();
        if (!StringUtils.hasText(content)) {
            throw new BizException("请填写动态内容");
        }
        if (content.length() > 500) {
            throw new BizException("正文最多 500 字");
        }
        List<String> images = request.getImages() == null ? List.of() : request.getImages().stream()
                .filter(StringUtils::hasText).map(String::trim).toList();
        if (images.size() > MAX_IMAGES) {
            throw new BizException("最多上传 " + MAX_IMAGES + " 张图片");
        }
        String mediaType = StringUtils.hasText(request.getMediaType())
                ? request.getMediaType().trim().toUpperCase(java.util.Locale.ROOT) : "IMAGE";
        if (!"IMAGE".equals(mediaType) && !"VIDEO".equals(mediaType)) {
            throw new BizException("动态类型只能是图文（IMAGE）或视频（VIDEO）");
        }
        String videoUrl = StringUtils.hasText(request.getVideoUrl()) ? request.getVideoUrl().trim() : null;
        if ("VIDEO".equals(mediaType)) {
            if (!StringUtils.hasText(videoUrl)) {
                throw new BizException("发布视频动态请先上传视频文件");
            }
            if (videoUrl.length() > 500) {
                throw new BizException("视频地址过长");
            }
        } else {
            videoUrl = null;
        }

        checkSensitive(userId, content);

        String songTitle = null;
        if (request.getSongId() != null) {
            MusicSong song = songMapper.selectById(request.getSongId());
            if (song == null) {
                throw new BizException("关联的歌曲不存在");
            }
            if (!singer.getId().equals(song.getArtistId())) {
                throw new BizException("只能关联自己名下的作品");
            }
            songTitle = song.getTitle();
        }

        Moment moment = new Moment();
        moment.setUserId(userId);
        moment.setSingerId(singer.getId());
        moment.setSingerName(singer.getName());
        moment.setContent(content);
        moment.setImages(images.isEmpty() ? null : String.join(",", images));
        moment.setMediaType(mediaType);
        moment.setVideoUrl(videoUrl);
        moment.setSongId(request.getSongId());
        moment.setSongTitle(songTitle);
        moment.setStatus(STATUS_PUBLISHED);
        momentMapper.insert(moment);
        log.info("[动态] 歌手 {}（id={}）发布动态 id={}", singer.getName(), singer.getId(), moment.getId());
        return momentMapper.selectById(moment.getId());
    }

    /** 我的动态 */
    public PageResult<Moment> mine(Long userId, int page, int size) {
        Page<Moment> p = momentMapper.selectPage(pageParam(page, size),
                new LambdaQueryWrapper<Moment>()
                        .eq(Moment::getUserId, userId)
                        .eq(Moment::getStatus, STATUS_PUBLISHED)
                        .orderByDesc(Moment::getId));
        return toResult(p);
    }

    /** 某歌手的动态（公开） */
    public PageResult<Moment> bySinger(Long singerId, int page, int size) {
        Page<Moment> p = momentMapper.selectPage(pageParam(page, size),
                new LambdaQueryWrapper<Moment>()
                        .eq(Moment::getSingerId, singerId)
                        .eq(Moment::getStatus, STATUS_PUBLISHED)
                        .orderByDesc(Moment::getId));
        return toResult(p);
    }

    /** 全站动态流（公开） */
    public PageResult<Moment> feed(int page, int size) {
        Page<Moment> p = momentMapper.selectPage(pageParam(page, size),
                new LambdaQueryWrapper<Moment>()
                        .eq(Moment::getStatus, STATUS_PUBLISHED)
                        .orderByDesc(Moment::getId));
        return toResult(p);
    }

    /** 删除自己的动态（逻辑删除） */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long userId, Long momentId) {
        Moment moment = momentMapper.selectById(momentId);
        if (moment == null || STATUS_DELETED.equals(moment.getStatus())) {
            throw new BizException("动态不存在");
        }
        if (!userId.equals(moment.getUserId())) {
            throw new BizException("只能删除自己发布的动态");
        }
        Moment update = new Moment();
        update.setId(momentId);
        update.setStatus(STATUS_DELETED);
        momentMapper.updateById(update);
        log.info("[动态] 用户 {} 删除动态 {}", userId, momentId);
    }

    private Page<Moment> pageParam(int page, int size) {
        return new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 50));
    }

    private PageResult<Moment> toResult(Page<Moment> p) {
        List<Moment> records = p.getRecords().stream().map(m -> {
            m.setImages(m.getImages() == null ? null : m.getImages());
            return m;
        }).collect(Collectors.toList());
        return PageResult.of(records, p.getTotal(), p.getCurrent(), p.getSize());
    }
    /** 敏感词过滤（SRS BR-08）：调用 library-service 统一词库，命中即拒绝 */
    private void checkSensitive(Long userId, String text) {
        try {
            Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("userId", userId);
            body.put("scene", "MOMENT");
            body.put("text", text);
            var resp = libraryClient.checkSensitive(body);
            Map<String, Object> data = resp == null ? null : resp.getData();
            if (data != null && Boolean.FALSE.equals(data.get("pass"))) {
                throw new BizException("内容包含敏感词「" + data.get("hitWord") + "」，请修改后再提交");
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[敏感词] 校验服务不可用，放行动态发布 userId={}：{}", userId, e.getMessage());
        }
    }
}