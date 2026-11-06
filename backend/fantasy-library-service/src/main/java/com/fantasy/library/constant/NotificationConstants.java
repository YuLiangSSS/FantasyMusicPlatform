package com.fantasy.library.constant;

/**
 * 消息通知类型 / 分类 / 接收者角色 常量
 * <p>
 * interact 类：reply（回复）、like（点赞）；
 * system 类：system（平台公告）；
 * 管理员待办预留：admin_appeal（申诉待办）、admin_report（举报待办）。
 * </p>
 */
public final class NotificationConstants {

    public static final String TYPE_REPLY = "reply";
    public static final String TYPE_LIKE = "like";
    public static final String TYPE_SYSTEM = "system";

    /** 管理员待办类型（数据层预留，业务触发由申诉 / 举报模块接入） */
    public static final String TYPE_ADMIN_APPEAL = "admin_appeal";
    public static final String TYPE_ADMIN_REPORT = "admin_report";

    public static final String CATEGORY_INTERACT = "interact";
    public static final String CATEGORY_SYSTEM = "system";
    /** 管理员后台待办（申诉/举报工单），不进入普通用户消息列表 */
    public static final String CATEGORY_ADMIN = "admin";
    /** 申诉结果通知（发给申诉用户，属 system 分类） */
    public static final String TYPE_APPEAL = "appeal";
    /** 举报处理结果通知（发给举报人，属 system 分类） */
    public static final String TYPE_REPORT = "report";

    public static final String ROLE_USER = "USER";
    public static final String ROLE_ADMIN = "ADMIN";

    private NotificationConstants() {
    }
}
