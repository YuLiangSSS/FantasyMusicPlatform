package com.fantasy.user.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理后台用户列表 VO（运营管理后台专用，含封禁状态）
 */
@Data
public class AdminUserVO {

    private Long id;
    private String username;
    private String nickname;
    private String avatarUrl;
    private String email;
    private String phone;

    /** USER / ADMIN */
    private String role;

    /** NORMAL / BANNED / PERMANENT_BANNED */
    private String status;

    /** NORMAL / EXPERIENCE / VIP */
    private String vipType;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime banEndTime;

    private Integer warningCount;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;
}
