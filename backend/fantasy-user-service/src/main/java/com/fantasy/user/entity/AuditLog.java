package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 后台操作审计日志（SVC-01：管理员关键操作留痕，便于追溯）
 */
@Data
@TableName("t_audit_log")
public class AuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 操作人用户ID */
    private Long operatorId;

    /** 操作人用户名（快照） */
    private String operatorName;

    /** 动作：BAN_USER / UNBAN_USER / HANDLE_APPEAL / PUBLISH_ANNOUNCEMENT ... */
    private String action;

    /** 操作对象类型：USER / APPEAL / NOTICE ... */
    private String targetType;

    /** 操作对象ID */
    private Long targetId;

    /** 操作详情（人读文案） */
    private String detail;

    /** 操作来源 IP（尽力记录） */
    private String ip;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
