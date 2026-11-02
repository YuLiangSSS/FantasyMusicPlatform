package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.library.dto.PlayProgressRequest;
import com.fantasy.library.entity.PlayProgress;
import com.fantasy.library.mapper.PlayProgressMapper;
import com.fantasy.library.service.PlayProgressService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 播放进度持久化：upsert 写入（每用户每歌一条），播放主流程之外的失败只记日志。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlayProgressServiceImpl implements PlayProgressService {

    private final PlayProgressMapper playProgressMapper;

    @Override
    public void save(Long userId, PlayProgressRequest request) {
        try {
            PlayProgress exist = playProgressMapper.selectOne(new LambdaQueryWrapper<PlayProgress>()
                    .eq(PlayProgress::getUserId, userId)
                    .eq(PlayProgress::getSongId, request.getSongId())
                    .last("limit 1"));
            if (exist == null) {
                PlayProgress progress = new PlayProgress();
                progress.setUserId(userId);
                progress.setSongId(request.getSongId());
                progress.setPositionSec(request.getPosition());
                progress.setDurationSec(request.getDuration());
                playProgressMapper.insert(progress);
            } else {
                exist.setPositionSec(request.getPosition());
                exist.setDurationSec(request.getDuration() == null ? exist.getDurationSec() : request.getDuration());
                playProgressMapper.updateById(exist);
            }
        } catch (Exception e) {
            log.warn("[播放进度] 保存失败 userId={} songId={}", userId, request.getSongId(), e);
        }
    }

    @Override
    public PlayProgress latest(Long userId) {
        return playProgressMapper.selectOne(new LambdaQueryWrapper<PlayProgress>()
                .eq(PlayProgress::getUserId, userId)
                .orderByDesc(PlayProgress::getUpdateTime)
                .last("limit 1"));
    }

    @Override
    public PlayProgress ofSong(Long userId, Long songId) {
        return playProgressMapper.selectOne(new LambdaQueryWrapper<PlayProgress>()
                .eq(PlayProgress::getUserId, userId)
                .eq(PlayProgress::getSongId, songId)
                .last("limit 1"));
    }
}
