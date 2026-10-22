package com.fantasy.user.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 修改基础资料：昵称 / 签名 / 性别 / 生日。
 * <p>邮箱与手机号属于账号安全信息，必须通过「隐私与安全」验证码换绑，不在此接口修改。</p>
 */
@Data
public class UpdateProfileRequest {

    @Size(min = 1, max = 20, message = "昵称长度为 1-20 个字符")
    private String nickname;

    @Size(max = 200, message = "个性签名最多 200 个字符")
    private String signature;

    @Pattern(regexp = "^(MALE|FEMALE|UNKNOWN)$", message = "性别参数不正确")
    private String gender;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate birthday;
}
