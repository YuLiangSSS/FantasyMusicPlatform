package com.fantasy.common.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 用户信息（对外返回，不含密码）
 */
@Data
public class UserVO implements Serializable {

    private Long id;
    /** 对外用户 ID：注册时自动生成的 8 位数字，可用于搜索加好友 */
    private String userNo;
    private String username;
    private String nickname;
    private String avatarUrl;
    private String signature;
    private String gender;
    private LocalDate birthday;
    private String email;
    private String phone;
    private String role;
    private String status;
    private String vipType;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime vipExpireTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    /** 是否设置了密码（用于前端展示） */
    private Boolean hasPassword = true;
}
