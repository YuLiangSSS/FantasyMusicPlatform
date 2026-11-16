package com.fantasy.library.service;

import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.library.dto.FavoriteState;

import java.util.List;

public interface FavoriteService {

    FavoriteState toggle(Long userId, Long songId, String sourceScene);

    FavoriteState favorite(Long userId, Long songId, String sourceScene);

    FavoriteState unfavorite(Long userId, Long songId);

    PageResult<SongVO> list(Long userId, int page, int size);

    List<Long> ids(Long userId);

    long count(Long userId);
}
