package com.fantasy.music.dto;

import lombok.Data;

import java.io.Serializable;

/** 关注 / 取关歌手后的最新状态：前端直接拿它更新按钮与粉丝数，不用再发一次详情请求 */
@Data
public class FollowResult implements Serializable {

    /** 当前用户是否已关注该歌手 */
    private boolean following;

    /** 最新的粉丝数（来自 cre_singer_info.follower_count） */
    private long followerCount;
}
