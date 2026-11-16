package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 用户实体（MySQL：t_user）
 */
@Data
@TableName("t_user")
public class User implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 对外用户 ID：注册时自动生成的 8 位数字，可被搜索 */
    private String userNo;

    private String username;

    private String password;

    /**
     * 是否设置过登录密码：1=设置过，0=短信/邮箱验证码自动建号（密码列只是随机占位）。
     * <p>为 0 时「隐私与安全」页允许免原密码直接设置密码；前端根据 UserVO.hasPassword 展示。</p>
     */
    private Integer passwordSet;

    private String nickname;

    private String avatarUrl;

    private String signature;

    /** MALE / FEMALE / UNKNOWN */
    private String gender;

    private LocalDate birthday;

    private String email;

    private String phone;

    /** USER / ADMIN */
    private String role;

    /** NORMAL / BANNED / PERMANENT_BANNED */
    private String status;

    private LocalDateTime banEndTime;

    private Integer warningCount;

    /** 令牌版本号：改密/重置密码后自增，旧 JWT 立即失效（ACC-04 强制下线） */
    private Integer tokenVersion;

    /** 实名姓名（ACC-05：收款账户一致性校验） */
    private String realName;

    /** 实名证件号（AES 加密存储） */
    private String idCardNoEnc;

    /** NORMAL / EXPERIENCE / VIP */
    private String vipType;

    private LocalDateTime vipExpireTime;

    private Long currentPlayerSkin;

    private Long currentProfileSkin;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
