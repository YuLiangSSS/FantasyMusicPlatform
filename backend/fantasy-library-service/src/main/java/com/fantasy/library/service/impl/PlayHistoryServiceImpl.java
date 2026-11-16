package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.dto.PlayHistoryItemVO;
import com.fantasy.library.dto.PlayHistoryRequest;
import com.fantasy.library.entity.PlayHistory;
import com.fantasy.library.mapper.PlayHistoryMapper;
import com.fantasy.library.service.PlayHistoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    @Override
    public PageResult<PlayHistoryItemVO> page(Long userId, int page, int size, String fromDate, String toDate,
                                              Boolean completed) {
        int p = Math.max(page, 1);
        int s = Math.max(1, Math.min(size, 100));
        LambdaQueryWrapper<PlayHistory> qw = new LambdaQueryWrapper<PlayHistory>()
                .eq(PlayHistory::getUserId, userId)
                .eq(PlayHistory::getActionType, "PLAY");
        if (StringUtils.hasText(fromDate)) {
            qw.ge(PlayHistory::getCreateTime, LocalDate.parse(fromDate.trim()).atStartOfDay());
        }
        if (StringUtils.hasText(toDate)) {
            qw.lt(PlayHistory::getCreateTime, LocalDate.parse(toDate.trim()).plusDays(1).atStartOfDay());
        }
        if (completed != null) {
            qw.eq(PlayHistory::getIsCompleted, completed);
        }
        qw.orderByDesc(PlayHistory::getCreateTime);
        IPage<PlayHistory> pg = playHistoryMapper.selectPage(new Page<>(p, s), qw);
        List<PlayHistory> records = pg.getRecords();
        Map<Long, SongVO> songMap = new HashMap<>();
        if (!records.isEmpty()) {
            try {
                List<Long> songIds = records.stream().map(PlayHistory::getSongId).distinct().toList();
                for (SongVO song : musicGateway.songs(songIds)) {
                    songMap.put(song.getId(), song);
                }
            } catch (Exception e) {
                log.warn("[播放历史] 批量取歌失败 userId={}：{}", userId, e.getMessage());
            }
        }
        List<PlayHistoryItemVO> items = new ArrayList<>();
        for (PlayHistory h : records) {
            PlayHistoryItemVO vo = new PlayHistoryItemVO();
            vo.setId(h.getId());
            vo.setSongId(h.getSongId());
            vo.setCompleted(Boolean.TRUE.equals(h.getIsCompleted()));
            vo.setPlayDuration(h.getPlayDuration());
            vo.setCreateTime(h.getCreateTime());
            SongVO song = songMap.get(h.getSongId());
            if (song != null) {
                vo.setTitle(song.getTitle());
                vo.setArtistName(song.getArtistName());
                vo.setCoverUrl(song.getCoverUrl());
            }
            items.add(vo);
        }
        return PageResult.of(items, pg.getTotal(), p, s);
    }

    @Override
    public void delete(Long userId, Long recordId) {
        PlayHistory history = playHistoryMapper.selectById(recordId);
        if (history == null || !userId.equals(history.getUserId())) {
            throw new BizException("播放记录不存在");
        }
        playHistoryMapper.deleteById(recordId);
    }

    @Override
    public int clear(Long userId) {
        return playHistoryMapper.delete(new LambdaQueryWrapper<PlayHistory>()
                .eq(PlayHistory::getUserId, userId)
                .eq(PlayHistory::getActionType, "PLAY"));
    }
}
