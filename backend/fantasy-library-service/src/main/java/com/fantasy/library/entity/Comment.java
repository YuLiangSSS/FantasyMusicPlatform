package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 歌曲评论（论坛）
 * <p>root_id 为 null 表示根评论；非空表示楼中楼回复，指向所属根评论。</p>
 */
@Data
@TableName("t_comment")
public class Comment {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long songId;

    private Long userId;

    /** 根评论ID：null 表示根评论，非空表示对根评论的回复 */
    private Long rootId;

    /** 回复目标用户ID（楼中楼时指向被回复的人，缺省为根评论作者） */
    private Long replyToUserId;

    /** 评论内容：1-500 字 */
    private String content;

    /** 点赞数（冗余计数，点赞/取消点赞时同步维护） */
    private Integer likeCount;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
