package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户消息通知偏好（MySQL：t_user_settings）
 */
@Data
@TableName("t_user_settings")
public class UserSettings implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 评论与回复通知 */
    private Boolean notifyComment;

    /** 点赞通知 */
    private Boolean notifyLike;

    /** 新增关注通知 */
    private Boolean notifyFollow;

    /** 私信通知 */
    private Boolean notifyMsg;

    /** 系统与平台公告 */
    private Boolean notifySystem;

    /** 默认音质偏好：STANDARD / HQ / LOSSLESS（ACC-03） */
    private String preferredQuality;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
