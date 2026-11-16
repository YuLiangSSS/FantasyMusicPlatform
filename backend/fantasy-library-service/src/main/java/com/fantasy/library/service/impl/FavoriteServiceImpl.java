package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.dto.FavoriteState;
import com.fantasy.library.entity.Favorite;
import com.fantasy.library.entity.PlayHistory;
import com.fantasy.library.mapper.FavoriteMapper;
import com.fantasy.library.mapper.PlayHistoryMapper;
import com.fantasy.library.service.FavoriteService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class FavoriteServiceImpl implements FavoriteService {

    private final FavoriteMapper favoriteMapper;
    private final PlayHistoryMapper playHistoryMapper;
    private final MusicGateway musicGateway;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FavoriteState toggle(Long userId, Long songId, String sourceScene) {
        Favorite exists = find(userId, songId);
        if (exists != null) {
            favoriteMapper.deleteById(exists.getId());
            return new FavoriteState(false, countBySong(songId));
        }
        SongVO song = musicGateway.song(songId);
        requireNotFrozen(song);
        // 并发双击/超时重试时两个请求都会走到这里，由 uk_user_song 兜底：冲突即视为已收藏（幂等）
        try {
            Favorite favorite = new Favorite();
            favorite.setUserId(userId);
            favorite.setSongId(songId);
            favorite.setSourceScene(normalizeScene(sourceScene));
            favoriteMapper.insert(favorite);
            recordBehavior(userId, songId);
        } catch (DuplicateKeyException e) {
            log.warn("[收藏] 并发重复收藏，按已收藏处理 userId={} songId={}", userId, songId);
        }
        return new FavoriteState(true, countBySong(songId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FavoriteState favorite(Long userId, Long songId, String sourceScene) {
        Favorite exists = find(userId, songId);
        if (exists == null) {
            SongVO song = musicGateway.song(songId);
            requireNotFrozen(song);
            try {
                Favorite favorite = new Favorite();
                favorite.setUserId(userId);
                favorite.setSongId(songId);
                favorite.setSourceScene(normalizeScene(sourceScene));
                favoriteMapper.insert(favorite);
                recordBehavior(userId, songId);
            } catch (DuplicateKeyException e) {
                // 幂等：另一位并发请求已经插入了同一条收藏，不重复记行为流水
                log.warn("[收藏] 并发重复收藏，按已收藏处理 userId={} songId={}", userId, songId);
            }
        }
        return new FavoriteState(true, countBySong(songId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FavoriteState unfavorite(Long userId, Long songId) {
        Favorite exists = find(userId, songId);
        if (exists != null) {
            favoriteMapper.deleteById(exists.getId());
        }
        return new FavoriteState(false, countBySong(songId));
    }

    @Override
    public PageResult<SongVO> list(Long userId, int page, int size) {
        Page<Favorite> pageParam = new Page<>(Math.max(page, 1), Math.max(Math.min(size, 50), 1));
        Page<Favorite> result = favoriteMapper.selectPage(pageParam, new LambdaQueryWrapper<Favorite>()
                .eq(Favorite::getUserId, userId)
                .orderByDesc(Favorite::getCreateTime));
        List<Long> songIds = result.getRecords().stream().map(Favorite::getSongId).toList();
        List<SongVO> songs = musicGateway.songs(songIds);
        return PageResult.of(songs, result.getTotal(), pageParam.getCurrent(), pageParam.getSize());
    }

    @Override
    public List<Long> ids(Long userId) {
        return favoriteMapper.selectList(new LambdaQueryWrapper<Favorite>()
                        .eq(Favorite::getUserId, userId)
                        .orderByDesc(Favorite::getCreateTime))
                .stream().map(Favorite::getSongId).toList();
    }

    @Override
    public long count(Long userId) {
        return favoriteMapper.selectCount(new LambdaQueryWrapper<Favorite>().eq(Favorite::getUserId, userId));
    }

    /** PL-01：冻结歌曲不可收藏 */
    private void requireNotFrozen(SongVO song) {
        if (song != null && song.getFreezeStatus() != null && song.getFreezeStatus() == 1) {
            throw new com.fantasy.common.exception.BizException("该歌曲已冻结，无法收藏");
        }
    }

    /** 收藏来源场景归一化：仅接受白名单值，缺省 SEARCH */
    private String normalizeScene(String scene) {
        if (scene == null) {
            return "OTHER";
        }
        String s = scene.trim().toUpperCase(java.util.Locale.ROOT);
        return switch (s) {
            case "SEARCH", "RECOMMEND", "PLAYLIST", "PLAYER", "OTHER" -> s;
            default -> "OTHER";
        };
    }

    private Favorite find(Long userId, Long songId) {        return favoriteMapper.selectOne(new LambdaQueryWrapper<Favorite>()
                .eq(Favorite::getUserId, userId)
                .eq(Favorite::getSongId, songId)
                .last("limit 1"));
    }

    /**
     * 收藏行为同时写入 t_play_history（action_type=FAVORITE），
     * 供「猜你喜欢」统计流派偏好；取消收藏不回删，保留真实的行为流水。
     */
    private void recordBehavior(Long userId, Long songId) {
        PlayHistory history = new PlayHistory();
        history.setUserId(userId);
        history.setSongId(songId);
        history.setActionType("FAVORITE");
        history.setIsCompleted(false);
        history.setPlayDuration(0);
        playHistoryMapper.insert(history);
    }

    private long countBySong(Long songId) {
        return favoriteMapper.selectCount(new LambdaQueryWrapper<Favorite>().eq(Favorite::getSongId, songId));
    }
}
