package com.fantasy.user.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 当前用户 VIP 状态
 */
@Data
public class VipStatusVO implements Serializable {

    /** NORMAL / EXPERIENCE / VIP / SVIP */
    private String vipType;

    /** 权益等级：0 未开通 / 1 普通 VIP（含体验）/ 2 超级 SVIP */
    private Integer level;

    /** 展示名称：未开通 / 体验会员 / 普通会员 / 超级会员 */
    private String tierName;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime vipExpireTime;

    /** vipType != NORMAL 且到期时间晚于当前时间 */
    private Boolean active;

    /** vipType != NORMAL 且（无到期时间或已到期） */
    private Boolean expired;

    /** active 时向上取整的剩余天数（至少 1），否则 0 */
    private Integer remainingDays;

    /** expired 时已过期天数（向上取整，至少 1），否则 0 */
    private Integer expiredDays;

    /** 未开通 / 剩余 X 天 / 已过期 X 天 / 已永久开通 */
    private String remainingText;

    /**
     * 当前用户 role == TESTER。
     * <p>显式 getter/setter，避免 Jackson 把 Boolean 字段 isTester 当成 is-getter 序列化成 tester。</p>
     */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private Boolean isTester;

    private String username;

    private String nickname;

    /** 是否为亲密关系共享的会员权益（SRS VIP-02） */
    private Boolean shared;

    public Boolean getIsTester() {
        return isTester;
    }

    public void setIsTester(Boolean isTester) {
        this.isTester = isTester;
    }
}
