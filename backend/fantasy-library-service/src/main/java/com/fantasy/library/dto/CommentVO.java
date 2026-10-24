package com.fantasy.library.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 评论视图对象（根评论 / 楼中楼回复共用）
 */
@Data
public class CommentVO implements Serializable {

    private Long id;

    private Long songId;

    /** 评论作者ID（昵称/头像由前端调用 /api/user/profile/{id} 补全） */
    private Long userId;

    private String content;

    private Integer likeCount;

    /** 当前登录用户是否已点赞 */
    private Boolean liked;

    /** 是否为当前登录用户自己发表的评论 */
    private Boolean mine;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    /** 根评论ID：null 表示根评论 */
    private Long rootId;

    /** 回复目标用户ID（楼中楼） */
    private Long replyToUserId;

    /**
     * 回复目标昵称：后端不跨服务取用户信息，固定返回 null，
     * 由前端按 replyToUserId 批量解析。
     */
    private String replyToNickname;

    /** 根评论下挂载的楼中楼回复（按创建时间升序）；回复项恒为空列表 */
    private List<CommentVO> replies = new ArrayList<>();
}
