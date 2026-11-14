package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/** VIP 亲密关系共享（SRS VIP-02：把会员权益共享给好友） */
@Data
@TableName("t_vip_share")
public class VipShare implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 邀请人（VIP 持有者） */
    private Long ownerId;

    /** 接受邀请的好友 */
    private Long partnerId;

    private String code;

    /** PENDING / ACTIVE / REVOKED */
    private String status;

    private LocalDateTime acceptTime;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
