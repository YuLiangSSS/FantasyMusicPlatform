package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 封禁申诉实体（MySQL：t_appeal）
 * <p>status = PENDING 待处理 / APPROVED 已通过（解封）/ REJECTED 已驳回。</p>
 */
@Data
@TableName("t_appeal")
public class Appeal {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 封禁原因快照（提交时记录，避免后续变更丢失上下文） */
    private String banReason;

    /** 申诉理由（10-500 字） */
    private String reason;

    /** 凭证图片URL（JSON 数组字符串，最多 3 张） */
    private String evidenceUrls;

    /** PENDING / APPROVED / REJECTED */
    private String status;

    /** 驳回理由 */
    private String rejectReason;

    /** 处理人（管理员）ID */
    private Long handlerId;

    private LocalDateTime handleTime;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
