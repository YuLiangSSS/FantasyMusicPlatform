package com.fantasy.library.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 举报工单展示对象（用户看自己的、管理员看全量） */
@Data
public class ReportVO {

    private Long id;
    private Long reporterId;
    private String reporterName;
    private String targetType;
    private Long targetId;
    private String targetTitle;
    private Long targetUserId;
    private String reason;
    /** 原因中文（例如「侵权 / 版权问题」） */
    private String reasonText;
    private String detail;
    /** 举证材料图片地址（最多 3 张） */
    private java.util.List<String> evidenceUrls;
    private String status;
    /** 状态中文（待处理 / 已受理 / 已驳回） */
    private String statusText;
    private Long handlerId;
    private String handleNote;
    private LocalDateTime handleTime;
    /** 合并处理时并入的主工单ID */
    private Long mergeIntoId;
    private LocalDateTime createTime;
}
