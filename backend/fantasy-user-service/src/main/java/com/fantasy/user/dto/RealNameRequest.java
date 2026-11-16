package com.fantasy.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 实名认证（SRS ACC-05：轻量实名体系，用于收款账户一致性校验）。
 */
@Data
public class RealNameRequest {

    @NotBlank(message = "请填写真实姓名")
    @Size(min = 2, max = 32, message = "真实姓名长度为 2-32 位")
    private String realName;

    /** 证件号：18 位身份证（末位可为 X）或 15 位 */
    @NotBlank(message = "请填写证件号")
    @Pattern(regexp = "^\\d{15}$|^\\d{17}[0-9Xx]$", message = "证件号格式不正确")
    private String idCardNo;
}
