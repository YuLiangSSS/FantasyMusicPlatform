package com.fantasy.library.dto;

import lombok.Data;

/**
 * 发表评论 / 楼中楼回复请求
 */
@Data
public class CommentCreateRequest {

    /** 歌曲ID（必填） */
    private Long songId;

    /** 评论内容：trim 后 1-200 字 */
    private String content;

    /** 根评论ID：null 表示发表根评论，非空表示楼中楼回复 */
    private Long rootId;

    /** 回复目标用户ID：楼中楼回复缺省取根评论作者 */
    private Long replyToUserId;
}
