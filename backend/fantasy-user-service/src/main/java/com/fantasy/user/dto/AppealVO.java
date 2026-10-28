package com.fantasy.user.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 申诉记录 VO
 */
@Data
public class AppealVO {

    private Long id;
    private Long userId;
    private String username;
    private String nickname;
    private String avatarUrl;

    /** 封禁原因快照 */
    private String banReason;

    /** 申诉理由 */
    private String reason;

    /** 凭证图片URL列表 */
    private List<String> evidenceUrls;

    /** PENDING / APPROVED / REJECTED */
    private String status;

    private String rejectReason;

    private Long handlerId;
    private String handlerName;

    private LocalDateTime handleTime;
    private LocalDateTime createTime;
}
