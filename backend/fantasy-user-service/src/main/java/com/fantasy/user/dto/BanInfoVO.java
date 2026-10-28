package com.fantasy.user.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 封禁信息（封禁提示页展示）
 */
@Data
public class BanInfoVO {

    /** NORMAL / BANNED / PERMANENT_BANNED */
    private String status;

    private String banReason;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime banEndTime;

    /** 封禁天数（0=永久） */
    private Integer days;
}
