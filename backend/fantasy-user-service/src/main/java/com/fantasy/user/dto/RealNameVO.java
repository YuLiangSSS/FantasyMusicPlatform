package com.fantasy.user.dto;

import lombok.Data;

/**
 * 实名状态（SRS ACC-05）：仅返回是否已实名与脱敏信息，不返回完整证件号。
 */
@Data
public class RealNameVO {

    /** 是否已完成实名认证 */
    private Boolean verified;

    /** 真实姓名（已实名时返回） */
    private String realName;

    /** 证件号（脱敏，保留前 3 后 4） */
    private String maskedIdCardNo;
}
