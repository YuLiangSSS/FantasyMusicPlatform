package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/** 关注关系（单向） */
@Data
@TableName("t_user_follow")
public class UserFollow implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关注者 */
    private Long userId;

    /** 被关注者 */
    private Long targetId;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
