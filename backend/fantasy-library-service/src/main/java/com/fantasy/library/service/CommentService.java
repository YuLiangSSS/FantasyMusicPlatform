package com.fantasy.library.service;

import com.fantasy.library.dto.CommentCreateRequest;
import com.fantasy.library.dto.CommentLikeResult;
import com.fantasy.library.dto.CommentPageVO;
import com.fantasy.library.dto.CommentVO;
import com.fantasy.library.dto.HotSongCommentVO;
import com.fantasy.library.dto.UserCommentVO;

import java.util.List;

/**
 * 歌曲论坛（评论区）服务
 */
public interface CommentService {

    /**
     * 分页获取歌曲评论：只分页根评论，每条根评论附带全部楼中楼回复
     *
     * @param userId 当前登录用户（用于 liked / mine）
     * @param songId 歌曲ID
     * @param page   页码（从 1 开始）
     * @param size   每页根评论数量
     * @param sort   排序方式：hot=点赞数倒序，latest=创建时间倒序
     */
    CommentPageVO page(Long userId, Long songId, int page, int size, String sort);

    /** 发表评论或楼中楼回复 */
    CommentVO create(Long userId, CommentCreateRequest request);

    /** 点赞 / 取消点赞（切换，用户维度幂等） */
    CommentLikeResult toggleLike(Long userId, Long commentId);

    /**
     * 删除评论：仅作者本人，管理员可删任意；
     * 删除根评论时级联删除其回复与点赞记录
     */
    void delete(Long userId, Long commentId, boolean admin);

    /** 热门讨论歌曲：按评论数倒序，并用曲库服务补全歌曲信息 */
    List<HotSongCommentVO> hotSongs(int limit);

    /** 某用户最近发表的乐评（用户主页时间轴用，补全歌曲标题 / 封面） */
    List<UserCommentVO> userComments(Long userId, int limit);
}
