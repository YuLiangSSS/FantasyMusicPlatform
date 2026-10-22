package com.fantasy.library.service;

import com.fantasy.library.dto.GuessLikeResult;

public interface RecommendService {

    /**
     * 「猜你喜欢」
     *
     * @param page    批次页码（从 1 开始，用于「换一批」）
     * @param size    每批数量
     * @param refresh 是否忽略缓存重新计算推荐池
     */
    GuessLikeResult guessLike(Long userId, int page, int size, boolean refresh);
}
