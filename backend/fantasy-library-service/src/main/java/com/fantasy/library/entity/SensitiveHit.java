package com.fantasy.library.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 敏感词命中留痕（MySQL：t_sensitive_hit，SRS BR-08 / ADM-04） */
@Data
@TableName("t_sensitive_hit")
public class SensitiveHit {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 场景：COMMENT / MOMENT / PROFILE / MESSAGE */
    private String scene;

    private String hitWord;

    /** 内容片段（截断保存，便于复核） */
    private String excerpt;

    private LocalDateTime createTime;
}