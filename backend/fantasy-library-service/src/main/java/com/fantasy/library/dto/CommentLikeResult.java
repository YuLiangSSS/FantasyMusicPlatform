package com.fantasy.library.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 点赞 / 取消点赞结果
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CommentLikeResult implements Serializable {

    /** 当前用户点赞后的状态：true 已点赞 / false 已取消 */
    private Boolean liked;

    /** 该评论最新点赞数 */
    private Integer likeCount;
}
