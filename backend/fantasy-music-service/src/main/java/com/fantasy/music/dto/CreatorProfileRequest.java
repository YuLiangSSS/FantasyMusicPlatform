package com.fantasy.music.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 开通音乐人（歌手）身份 / 编辑自己的歌手资料。
 *
 * <p>歌手本质是用户，只是多一个音乐人身份：开通时在 {@code cre_singer_info} 里建一条
 * {@code user_id = 当前登录用户} 的资料，并把 {@code t_user.role} 升级为 ARTIST。</p>
 */
@Data
public class CreatorProfileRequest {

    /** 艺名（歌手名），唯一 */
    @NotBlank(message = "请填写艺名")
    @Size(max = 80, message = "艺名最多 80 个字符")
    private String name;

    @Size(max = 40, message = "地区最多 40 个字符")
    private String region;

    @Size(max = 40, message = "曲风最多 40 个字符")
    private String genre;

    @Size(max = 1000, message = "简介最多 1000 个字符")
    private String bio;

    @Size(max = 255, message = "头像地址过长")
    private String avatarUrl;

    @Size(max = 255, message = "封面地址过长")
    private String coverUrl;

    @Size(max = 120, message = "拼音过长")
    private String pinyin;

    @Size(max = 40, message = "首字母过长")
    private String initials;
}
