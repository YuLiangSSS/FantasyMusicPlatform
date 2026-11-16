package com.fantasy.library.service;

import com.fantasy.library.dto.DislikeItemVO;
import com.fantasy.library.dto.DislikeState;

import java.util.List;

/**
 * 用户负反馈（不感兴趣）
 */
public interface DislikeService {

    /** 标记不感兴趣；同一歌曲重复提交视为幂等 */
    DislikeState dislike(Long userId, Long songId);

    /** 撤销不感兴趣（前端 Toast 的「撤销」按钮） */
    DislikeState undo(Long userId, Long songId);

    /** 该用户标记过不感兴趣的歌曲 ID */
    List<Long> songIds(Long userId);

    /** 最近被频繁点「不感兴趣」的歌手 ID（推荐降权） */
    List<Long> mutedArtistIds(Long userId);

    /** 屏蔽列表（用于「不感兴趣」管理页，展示歌曲详情并支持撤销） */
    List<DislikeItemVO> blockedList(Long userId);
}
