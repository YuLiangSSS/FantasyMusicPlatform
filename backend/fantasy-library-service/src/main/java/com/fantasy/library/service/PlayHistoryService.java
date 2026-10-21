package com.fantasy.library.service;

import com.fantasy.common.model.SongVO;
import com.fantasy.library.dto.PlayHistoryRequest;

import java.util.List;

public interface PlayHistoryService {

    void record(Long userId, PlayHistoryRequest request);

    List<SongVO> recent(Long userId, int limit);
}
