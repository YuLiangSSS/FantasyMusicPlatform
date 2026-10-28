package com.fantasy.common.model;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 跨服务内部通知写入请求（用户服务申诉模块 → 消息通知中心）
 * <p>仅限服务间调用，由 X-Internal-Key 校验，外部不可伪造。</p>
 */
@Data
public class NotificationInternalRequest implements Serializable {

    /** 接收人ID列表（批量生成通知） */
    private List<Long> receiverIds;

    /** 接收者角色 USER / ADMIN */
    private String receiverRole;

    /** 消息类型 */
    private String type;

    /** 分类 interact / system / admin */
    private String category;

    private String title;

    private String content;

    /** 关联业务ID（如申诉ID） */
    private Long bizId;

    /** 关联歌曲ID */
    private Long songId;
}
