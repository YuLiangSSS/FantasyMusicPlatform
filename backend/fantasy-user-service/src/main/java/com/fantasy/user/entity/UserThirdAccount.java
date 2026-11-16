package com.fantasy.user.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 第三方收款账户绑定（SVC-01：星币提现的打款账户，如支付宝 / 微信）
 */
@Data
@TableName("t_user_third_account")
public class UserThirdAccount {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 收款渠道：ALIPAY / WECHAT / BANK */
    private String channel;

    /** 开户行（仅银行卡渠道有值，演示用途） */
    private String bankName;

    /** 收款人真实姓名 */
    private String accountName;

    /** 收款账号（AES 加密存储） */
    private String accountNo;

    /** 收款账号 SHA-256 摘要（去重比对用） */
    private String accountNoHash;

    /** 是否默认账户（每用户第一个绑定的为默认，供后续结算打款使用） */
    private Boolean isDefault;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;
}
