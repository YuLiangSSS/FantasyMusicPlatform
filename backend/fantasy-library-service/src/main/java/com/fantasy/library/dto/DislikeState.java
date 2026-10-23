package com.fantasy.library.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 「不感兴趣」操作结果
 */
@Data
@AllArgsConstructor
public class DislikeState {

    /** 当前是否处于不感兴趣状态 */
    private boolean disliked;

    /** 该用户累计的不感兴趣歌曲数 */
    private long total;
}
