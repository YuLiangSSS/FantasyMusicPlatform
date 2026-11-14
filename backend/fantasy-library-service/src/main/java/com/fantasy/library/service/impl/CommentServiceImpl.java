package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.library.client.AiModerationClient;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.dto.CommentCreateRequest;
import com.fantasy.library.dto.CommentLikeResult;
import com.fantasy.library.dto.CommentPageVO;
import com.fantasy.library.dto.CommentVO;
import com.fantasy.library.dto.HotSongCommentVO;
import com.fantasy.library.dto.UserCommentVO;
import com.fantasy.library.entity.Comment;
import com.fantasy.library.entity.CommentLike;
import com.fantasy.library.mapper.CommentLikeMapper;
import com.fantasy.library.mapper.CommentMapper;
import com.fantasy.library.service.CommentService;
import com.fantasy.library.service.NotificationService;
import com.fantasy.library.service.SensitiveWordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 歌曲论坛（评论区）实现
 * <p>
 * 两层结构：根评论（root_id = null）+ 楼中楼回复（root_id = 根评论ID）。
 * 分页只对根评论做分页，每条根评论一次性带出全部回复（数据量小）；
 * total 统计该歌曲全部评论（含回复）。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CommentServiceImpl implements CommentService {

    /** 评论内容最大长度（trim 后） */
    private static final int MAX_CONTENT_LENGTH = 200;

    /** 评论频率限制：1 分钟最多 3 条（SRS SOC-04） */
    private static final int RATE_LIMIT_PER_MINUTE = 3;

    /** 单页根评论数量上限 */
    private static final int MAX_PAGE_SIZE = 50;

    /** 热门讨论歌曲返回数量上限 */
    private static final int MAX_HOT_SONGS = 50;

    /** 用户主页乐评返回数量上限 */
    private static final int MAX_USER_COMMENTS = 50;

    // 评论业务错误码（3101-3110，不改动 fantasy-common 的 ErrorCode）
    private static final int CODE_SONG_INVALID = 3101;
    private static final int CODE_CONTENT_INVALID = 3102;
    private static final int CODE_ROOT_NOT_FOUND = 3103;
    private static final int CODE_ROOT_MISMATCH = 3104;
    private static final int CODE_COMMENT_NOT_FOUND = 3105;
    private static final int CODE_NOT_OWNER = 3106;

    private final CommentMapper commentMapper;
    private final CommentLikeMapper commentLikeMapper;
    private final MusicGateway musicGateway;
    private final NotificationService notificationService;
    private final SensitiveWordService sensitiveWordService;
    private final AiModerationClient aiModerationClient;
    private final StringRedisTemplate redisTemplate;

    @Override
    public CommentPageVO page(Long userId, Long songId, int page, int size, String sort) {
        long current = Math.max(page, 1);
        long pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));

        CommentPageVO result = new CommentPageVO();
        result.setSongId(songId);
        result.setPage(current);
        result.setSize(pageSize);

        // total：该歌曲全部评论数量（含楼中楼回复）
        long total = commentMapper.selectCount(new LambdaQueryWrapper<Comment>().eq(Comment::getSongId, songId));
        result.setTotal(total);
        result.setPages(pageSize <= 0 ? 0 : (total + pageSize - 1) / pageSize);
        if (total <= 0) {
            result.setRecords(new ArrayList<>());
            return result;
        }

        // 只分页根评论：hot = 点赞数降序，latest = 创建时间降序
        LambdaQueryWrapper<Comment> rootWrapper = new LambdaQueryWrapper<Comment>()
                .eq(Comment::getSongId, songId)
                .isNull(Comment::getRootId);
        if ("hot".equalsIgnoreCase(sort)) {
            rootWrapper.orderByDesc(Comment::getLikeCount)
                    .orderByDesc(Comment::getCreateTime)
                    .orderByDesc(Comment::getId);
        } else {
            rootWrapper.orderByDesc(Comment::getCreateTime)
                    .orderByDesc(Comment::getId);
        }
        Page<Comment> rootPage = commentMapper.selectPage(new Page<>(current, pageSize), rootWrapper);
        List<Comment> roots = rootPage.getRecords();
        if (roots.isEmpty()) {
            result.setRecords(new ArrayList<>());
            return result;
        }

        // 一次性带出当前页根评论的全部回复（按创建时间升序）
        List<Long> rootIds = roots.stream().map(Comment::getId).toList();
        List<Comment> replies = commentMapper.selectList(new LambdaQueryWrapper<Comment>()
                .eq(Comment::getSongId, songId)
                .in(Comment::getRootId, rootIds)
                .orderByAsc(Comment::getCreateTime)
                .orderByAsc(Comment::getId));

        // 批量查询当前用户的点赞状态（根评论 + 回复一次查完）
        List<Long> allIds = new ArrayList<>(rootIds);
        allIds.addAll(replies.stream().map(Comment::getId).toList());
        Set<Long> likedIds = likedCommentIds(userId, allIds);
        Map<Long, List<Comment>> repliesByRoot = replies.stream()
                .collect(Collectors.groupingBy(Comment::getRootId, LinkedHashMap::new, Collectors.toList()));

        List<CommentVO> records = roots.stream().map(root -> {
            CommentVO vo = toVO(root, userId, likedIds);
            List<Comment> children = repliesByRoot.getOrDefault(root.getId(), List.of());
            vo.setReplies(children.stream().map(child -> toVO(child, userId, likedIds)).toList());
            return vo;
        }).collect(Collectors.toList());
        result.setRecords(records);
        return result;
    }

    /**
     * 评论频率限制（SRS SOC-04）：同一用户 1 分钟最多 3 条；按分钟桶计数，Redis 不可用时放行。
     */
    private void checkRateLimit(Long userId) {
        if (userId == null) {
            return;
        }
        try {
            String bucket = String.valueOf(System.currentTimeMillis() / 60000);
            String key = "comment:rate:" + userId + ":" + bucket;
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, Duration.ofMinutes(2));
            }
            if (count != null && count > RATE_LIMIT_PER_MINUTE) {
                throw new BizException(CODE_CONTENT_INVALID,
                        "评论太频繁了，1 分钟最多 " + RATE_LIMIT_PER_MINUTE + " 条，请稍后再试");
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[评论限流] Redis 不可用，放行：{}", e.getMessage());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommentVO create(Long userId, CommentCreateRequest request) {
        if (request == null || request.getSongId() == null) {
            throw new BizException(CODE_SONG_INVALID, "歌曲ID不能为空");
        }
        // 内容校验：trim 后 1-200 字（SRS SOC-04）
        String content = request.getContent() == null ? "" : request.getContent().trim();
        if (content.isEmpty()) {
            throw new BizException(CODE_CONTENT_INVALID, "评论内容不能为空");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new BizException(CODE_CONTENT_INVALID, "评论内容最多 " + MAX_CONTENT_LENGTH + " 字");
        }
        checkRateLimit(userId);
        // 敏感词过滤（SRS BR-08）：命中即拒绝并留痕
        sensitiveWordService.check(userId, "COMMENT", content);
        // 第二道防线：AI 语义复核（默认异步，不拖慢发布；AI 不可用时自动放行）
        if (!aiModerationClient.allow(userId, "COMMENT", content)) {
            throw new BizException(CODE_CONTENT_INVALID, "评论内容可能包含违规信息，请修改后再发");
        }

        Long songId = request.getSongId();
        requireSong(songId);

        Long rootId = normalizeId(request.getRootId());
        Long replyToUserId = normalizeId(request.getReplyToUserId());
        if (rootId != null) {
            // 楼中楼：根评论必须存在、同歌曲且本身是根评论
            Comment root = commentMapper.selectById(rootId);
            if (root == null) {
                throw new BizException(CODE_ROOT_NOT_FOUND, "要回复的评论不存在或已删除");
            }
            if (root.getRootId() != null) {
                throw new BizException(CODE_ROOT_NOT_FOUND, "楼中楼回复请指向根评论");
            }
            if (!songId.equals(root.getSongId())) {
                throw new BizException(CODE_ROOT_MISMATCH, "评论与歌曲不匹配，请刷新后重试");
            }
            // 回复目标缺省为根评论作者
            if (replyToUserId == null) {
                replyToUserId = root.getUserId();
            }
        } else {
            // 根评论没有回复目标
            replyToUserId = null;
        }

        Comment comment = new Comment();
        comment.setSongId(songId);
        comment.setUserId(userId);
        comment.setRootId(rootId);
        comment.setReplyToUserId(replyToUserId);
        comment.setContent(content);
        comment.setLikeCount(0);
        commentMapper.insert(comment);
        log.info("[发表评论] userId={} songId={} commentId={} rootId={} replyToUserId={}",
                userId, songId, comment.getId(), rootId, replyToUserId);
        // 互动联动：回复他人评论时向被回复人生成互动消息（内部过滤自己回复自己）
        notificationService.onCommentReply(comment);
        // 新评论：liked=false、mine=true、replies=[]
        return toVO(comment, userId, Set.of());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CommentLikeResult toggleLike(Long userId, Long commentId) {
        Comment comment = commentMapper.selectById(commentId);
        if (comment == null) {
            throw new BizException(CODE_COMMENT_NOT_FOUND, "评论不存在或已删除");
        }
        CommentLike exists = commentLikeMapper.selectOne(new LambdaQueryWrapper<CommentLike>()
                .eq(CommentLike::getCommentId, commentId)
                .eq(CommentLike::getUserId, userId)
                .last("limit 1"));
        boolean liked;
        if (exists != null) {
            // 只有真正删掉了点赞行才递减计数：并发取消时另一个线程可能已经删除，
            // deleteById 返回 0 却继续 -1 会让 like_count 比明细少且不可逆
            int removed = commentLikeMapper.deleteById(exists.getId());
            if (removed > 0) {
                commentMapper.decreaseLikeCount(commentId);
                notificationService.onCommentUnliked(comment, userId);
            }
            liked = false;
        } else {
            CommentLike like = new CommentLike();
            like.setCommentId(commentId);
            like.setUserId(userId);
            try {
                commentLikeMapper.insert(like);
                commentMapper.increaseLikeCount(commentId);
                // 互动联动：向评论作者生成点赞消息（内部过滤自己点赞自己）
                notificationService.onCommentLiked(comment, userId);
                liked = true;
            } catch (DuplicateKeyException e) {
                // 并发重复点赞由 uk_comment_user 兜底，视为已点赞（幂等）
                log.warn("[评论点赞] 并发重复点赞 commentId={} userId={}", commentId, userId);
                liked = true;
            }
        }
        // 回读最新点赞数，保证返回给前端的计数准确
        Comment latest = commentMapper.selectById(commentId);
        int likeCount = latest == null || latest.getLikeCount() == null ? 0 : latest.getLikeCount();
        return new CommentLikeResult(liked, likeCount);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long userId, Long commentId, boolean admin) {
        Comment comment = commentMapper.selectById(commentId);
        if (comment == null) {
            throw new BizException(CODE_COMMENT_NOT_FOUND, "评论不存在或已删除");
        }
        // 越权校验：仅作者本人，管理员可删任意
        if (!admin && !Objects.equals(comment.getUserId(), userId)) {
            throw new BizException(CODE_NOT_OWNER, "只能删除自己发表的评论");
        }
        if (comment.getRootId() != null) {
            // 回复：删除自身与点赞记录，并清理相关互动通知
            commentLikeMapper.delete(new LambdaQueryWrapper<CommentLike>()
                    .eq(CommentLike::getCommentId, commentId));
            commentMapper.deleteById(commentId);
            notificationService.removeByComments(List.of(commentId));
            log.info("[删除评论] operator={} admin={} commentId={} 类型=回复", userId, admin, commentId);
            return;
        }
        // 根评论：级联删除其全部回复与点赞记录（单事务保证一致性）
        List<Long> replyIds = commentMapper.selectList(new LambdaQueryWrapper<Comment>()
                        .eq(Comment::getRootId, commentId))
                .stream().map(Comment::getId).toList();
        commentMapper.delete(new LambdaQueryWrapper<Comment>().eq(Comment::getRootId, commentId));
        commentLikeMapper.delete(new LambdaQueryWrapper<CommentLike>()
                .eq(CommentLike::getCommentId, commentId));
        if (!replyIds.isEmpty()) {
            commentLikeMapper.delete(new LambdaQueryWrapper<CommentLike>()
                    .in(CommentLike::getCommentId, replyIds));
        }
        commentMapper.deleteById(commentId);
        List<Long> removedIds = new ArrayList<>(replyIds);
        removedIds.add(commentId);
        notificationService.removeByComments(removedIds);
        log.info("[删除评论] operator={} admin={} commentId={} 类型=根评论 级联回复数={}",
                userId, admin, commentId, replyIds.size());
    }

    @Override
    public List<HotSongCommentVO> hotSongs(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_HOT_SONGS));
        List<Map<String, Object>> rows = commentMapper.selectHotSongs(safeLimit);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        // 保持 SQL 输出顺序：songId -> commentCount
        Map<Long, Long> countBySong = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Long songId = toLong(row.get("songId"), row.get("song_id"));
            if (songId == null) {
                continue;
            }
            Long commentCount = toLong(row.get("commentCount"), row.get("comment_count"));
            countBySong.put(songId, commentCount == null ? 0L : commentCount);
        }
        if (countBySong.isEmpty()) {
            return List.of();
        }
        List<SongVO> songs;
        try {
            songs = musicGateway.songs(new ArrayList<>(countBySong.keySet()));
        } catch (Exception e) {
            // 展示型模块：曲库异常时降级为空列表，前端会回退展示「全站热歌」
            log.warn("[热门讨论歌曲] 曲库服务补全歌曲失败，降级为空列表：{}", e.getMessage());
            return List.of();
        }
        Map<Long, SongVO> songMap = songs.stream()
                .filter(song -> song != null && song.getId() != null)
                .collect(Collectors.toMap(SongVO::getId, Function.identity(), (a, b) -> a));
        List<HotSongCommentVO> result = new ArrayList<>();
        for (Map.Entry<Long, Long> entry : countBySong.entrySet()) {
            SongVO song = songMap.get(entry.getKey());
            if (song == null) {
                // 歌曲已下架：跳过，避免前端拿到空歌曲卡片
                continue;
            }
            result.add(new HotSongCommentVO(song, entry.getValue()));
        }
        return result;
    }

    /** 用户主页：某用户最近发表的乐评（根评论与楼中楼回复都算），歌曲信息由曲库服务补全 */
    @Override
    public List<UserCommentVO> userComments(Long userId, int limit) {
        if (userId == null || userId <= 0) {
            return List.of();
        }
        int safeLimit = Math.max(1, Math.min(limit, MAX_USER_COMMENTS));
        List<Comment> rows = commentMapper.selectList(new LambdaQueryWrapper<Comment>()
                .eq(Comment::getUserId, userId)
                .orderByDesc(Comment::getId)
                .last("limit " + safeLimit));
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> songIds = rows.stream().map(Comment::getSongId).filter(Objects::nonNull).distinct().toList();
        Map<Long, SongVO> songMap;
        try {
            songMap = musicGateway.songs(songIds).stream()
                    .filter(song -> song != null && song.getId() != null)
                    .collect(Collectors.toMap(SongVO::getId, Function.identity(), (a, b) -> a));
        } catch (Exception e) {
            // 展示型模块：曲库异常时降级为空列表，用户主页仍能看其它动态
            log.warn("[用户主页乐评] 曲库服务补全歌曲失败，降级为空列表：{}", e.getMessage());
            return List.of();
        }
        List<UserCommentVO> result = new ArrayList<>();
        for (Comment comment : rows) {
            SongVO song = songMap.get(comment.getSongId());
            if (song == null) {
                // 歌曲已下架：跳过，避免时间轴里出现点不开的条目
                continue;
            }
            UserCommentVO vo = new UserCommentVO();
            vo.setId(comment.getId());
            vo.setSongId(comment.getSongId());
            vo.setSongTitle(song.getTitle());
            vo.setSongCoverUrl(song.getCoverUrl());
            vo.setContent(comment.getContent());
            vo.setLikeCount(comment.getLikeCount() == null ? 0 : comment.getLikeCount());
            vo.setRootId(comment.getRootId());
            vo.setCreateTime(comment.getCreateTime());
            result.add(vo);
        }
        return result;
    }

    // ---------------------------------------------------------------- 私有方法

    /**
     * 校验歌曲存在（跨服务调用）。
     * <p>MusicGateway 对「歌曲不存在」与「曲库服务不可用」抛不同文案，
     * 这里统一转成评论业务的错误码 3101，保证前端提示友好。</p>
     */
    private void requireSong(Long songId) {
        try {
            musicGateway.song(songId);
        } catch (BizException e) {
            String message = e.getMessage() == null || e.getMessage().isBlank()
                    ? "歌曲不存在，无法发表评论" : e.getMessage();
            log.warn("[发表评论] 歌曲校验失败 songId={}：{}", songId, message);
            throw new BizException(CODE_SONG_INVALID, message);
        }
    }

    /** 批量查询当前用户对指定评论的点赞集合 */
    private Set<Long> likedCommentIds(Long userId, List<Long> commentIds) {
        if (userId == null || commentIds == null || commentIds.isEmpty()) {
            return Set.of();
        }
        return commentLikeMapper.selectList(new LambdaQueryWrapper<CommentLike>()
                        .eq(CommentLike::getUserId, userId)
                        .in(CommentLike::getCommentId, commentIds))
                .stream().map(CommentLike::getCommentId).collect(Collectors.toSet());
    }

    /** 实体转 VO（昵称不由后端补全，replyToNickname 固定 null） */
    private CommentVO toVO(Comment comment, Long userId, Set<Long> likedIds) {
        CommentVO vo = new CommentVO();
        vo.setId(comment.getId());
        vo.setSongId(comment.getSongId());
        vo.setUserId(comment.getUserId());
        vo.setContent(comment.getContent());
        vo.setLikeCount(comment.getLikeCount() == null ? 0 : comment.getLikeCount());
        vo.setLiked(likedIds != null && likedIds.contains(comment.getId()));
        vo.setMine(Objects.equals(comment.getUserId(), userId));
        vo.setCreateTime(comment.getCreateTime());
        vo.setRootId(comment.getRootId());
        vo.setReplyToUserId(comment.getReplyToUserId());
        vo.setReplyToNickname(null);
        vo.setReplies(new ArrayList<>());
        return vo;
    }

    /** 规范化前端可能传来的 0 / 负数 ID 为 null */
    private Long normalizeId(Long id) {
        return id == null || id <= 0 ? null : id;
    }

    /** 兼容 Map 结果的驼峰 / 下划线列名取值 */
    private Long toLong(Object... values) {
        for (Object value : values) {
            if (value instanceof Number number) {
                return number.longValue();
            }
            if (value instanceof String text && !text.isBlank()) {
                try {
                    return Long.parseLong(text.trim());
                } catch (NumberFormatException ignored) {
                    // 忽略无法解析的值，继续尝试下一个候选
                }
            }
        }
        return null;
    }
}
