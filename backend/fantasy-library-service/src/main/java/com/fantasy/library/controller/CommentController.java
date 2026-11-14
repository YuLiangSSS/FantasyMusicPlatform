package com.fantasy.library.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.CommentCreateRequest;
import com.fantasy.library.dto.CommentLikeResult;
import com.fantasy.library.dto.CommentPageVO;
import com.fantasy.library.dto.CommentVO;
import com.fantasy.library.dto.HotSongCommentVO;
import com.fantasy.library.dto.UserCommentVO;
import com.fantasy.library.service.CommentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 歌曲论坛（评论区）接口
 */
@RestController
@RequestMapping("/api/library/comments")
@RequiredArgsConstructor
public class CommentController {

    private final CommentService commentService;

    /**
     * 分页获取歌曲评论：根评论分页，每条根评论附带楼中楼回复
     *
     * @param songId 歌曲ID
     * @param page   页码（从 1 开始）
     * @param size   每页根评论数量
     * @param sort   hot=最热（点赞数倒序） / latest=最新（创建时间倒序）
     */
    @GetMapping
    public Result<CommentPageVO> page(@RequestParam Long songId,
                                      @RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "10") int size,
                                      @RequestParam(defaultValue = "latest") String sort) {
        return Result.success(commentService.page(UserContext.requireUserId(), songId, page, size, sort));
    }

    /** 发表评论或楼中楼回复 */
    @PostMapping
    public Result<CommentVO> create(@RequestBody CommentCreateRequest request) {
        return Result.success("评论发表成功", commentService.create(UserContext.requireUserId(), request));
    }

    /** 点赞 / 取消点赞（切换） */
    @PostMapping("/{id}/like")
    public Result<CommentLikeResult> toggleLike(@PathVariable Long id) {
        return Result.success(commentService.toggleLike(UserContext.requireUserId(), id));
    }

    /** 删除自己的评论（管理员可删任意；删除根评论时级联删除回复与点赞） */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        commentService.delete(UserContext.requireUserId(), id, UserContext.isAdmin());
        return Result.success("评论已删除", null);
    }

    /** 热门讨论歌曲（按评论数倒序，曲库服务补全歌曲信息） */
    @GetMapping("/hot-songs")
    public Result<List<HotSongCommentVO>> hotSongs(@RequestParam(defaultValue = "10") int limit) {
        return Result.success(commentService.hotSongs(limit));
    }

    /** 某用户最近发表的乐评（用户主页时间轴用，需要登录） */
    @GetMapping("/user/{userId}")
    public Result<List<UserCommentVO>> userComments(@PathVariable Long userId,
                                                    @RequestParam(defaultValue = "20") int limit) {
        return Result.success(commentService.userComments(userId, limit));
    }
}
