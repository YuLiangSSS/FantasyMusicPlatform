package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户冻结/解冻记录（SRS ADM-03，表 t_user_ban_record）。
 *
 * <p>每次管理员封禁 / 解封都写一条，供后台查询冻结历史与留痕。</p>
 */
@Data
@TableName("t_user_ban_record")
public class UserBanRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 操作管理员 */
    private Long adminId;

    /** BAN / UNBAN */
    private String action;

    /** 封禁天数（0 表示永久；解封记录为 0） */
    private Integer days;

    /** 封禁原因 / 解封备注 */
    private String reason;

    private LocalDateTime createTime;
}
