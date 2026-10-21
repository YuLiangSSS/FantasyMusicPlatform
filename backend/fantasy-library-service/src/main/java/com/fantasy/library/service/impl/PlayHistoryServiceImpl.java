package com.fantasy.library.service.impl;

import com.fantasy.common.model.SongVO;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.dto.PlayHistoryRequest;
import com.fantasy.library.entity.PlayHistory;
import com.fantasy.library.mapper.PlayHistoryMapper;
import com.fantasy.library.service.PlayHistoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlayHistoryServiceImpl implements PlayHistoryService {

    private final PlayHistoryMapper playHistoryMapper;
    private final MusicGateway musicGateway;

    @Override
    public void record(Long userId, PlayHistoryRequest request) {
        PlayHistory history = new PlayHistory();
        history.setUserId(userId);
        history.setSongId(request.getSongId());
        history.setActionType("PLAY");
        history.setIsCompleted(Boolean.TRUE.equals(request.getIsCompleted()));
        history.setPlayDuration(request.getPlayDuration() == null ? 0 : request.getPlayDuration());
        playHistoryMapper.insert(history);
    }

    @Override
    public List<SongVO> recent(Long userId, int limit) {
        List<Long> ids = playHistoryMapper.recentSongIds(userId, Math.max(1, Math.min(limit, 50)));
        if (ids.isEmpty()) {
            return List.of();
        }
        return musicGateway.songs(ids);
    }
}
