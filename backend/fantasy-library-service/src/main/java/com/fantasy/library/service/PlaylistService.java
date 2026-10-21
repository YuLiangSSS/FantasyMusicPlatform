package com.fantasy.library.service;

import com.fantasy.common.model.SongVO;
import com.fantasy.library.dto.PlaylistCreateRequest;
import com.fantasy.library.dto.PlaylistUpdateRequest;
import com.fantasy.library.dto.PlaylistVO;

import java.util.List;

public interface PlaylistService {

    PlaylistVO create(Long userId, PlaylistCreateRequest request);

    List<PlaylistVO> list(Long userId);

    PlaylistVO detail(Long userId, Long playlistId);

    PlaylistVO update(Long userId, Long playlistId, PlaylistUpdateRequest request);

    void delete(Long userId, Long playlistId);

    List<SongVO> songs(Long userId, Long playlistId);

    int addSongs(Long userId, Long playlistId, List<Long> songIds);

    void removeSong(Long userId, Long playlistId, Long songId);
}
