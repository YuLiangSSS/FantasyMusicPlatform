package com.fantasy.library.service;

import com.fantasy.common.result.PageResult;
import com.fantasy.library.dto.AnnouncementCreateRequest;
import com.fantasy.library.dto.NotificationCountsVO;
import com.fantasy.library.dto.NotificationVO;
import com.fantasy.library.entity.Comment;

import java.util.List;

/**
 * 消息通知中心服务
 */
public interface NotificationService {

    /** 未读消息数量（总数 + 按分类） */
    NotificationCountsVO unreadCounts(Long userId);

    /** 分页获取当前用户的消息列表（category 为空查全部） */
    PageResult<NotificationVO> page(Long userId, String category, int page, int size);

    /** 标记单条消息为已读（仅接收人本人） */
    void markRead(Long userId, Long id);

    /** 全部标记为已读（category 为空时作用于全部分类） */
    void markAllRead(Long userId, String category);

    /** 当前用户仍在有效期内的平台公告列表 */
    List<NotificationVO> validAnnouncements(Long userId);

    /**
     * 管理员发布公告：向全量用户批量写入 type=system 通知
     *
     * @return 送达用户数
     */
    int publishAnnouncement(Long adminId, AnnouncementCreateRequest request);

    // ---------------------------------------------------------------- 事件触发器
    // 以下方法由评论 / 点赞业务调用：内部吞掉异常并记录日志，绝不影响主流程。

    /** 评论被回复后触发（根评论、自己回复自己不产生通知） */
    void onCommentReply(Comment comment);

    /** 评论被点赞后触发（自己点赞自己不产生通知） */
    void onCommentLiked(Comment comment, Long likerUserId);

    /** 评论被取消点赞后触发：撤销对应点赞通知 */
    void onCommentUnliked(Comment comment, Long likerUserId);

    /** 评论（含级联回复）被删除后清理相关通知，避免死链 */
    void removeByComments(List<Long> commentIds);
}
