package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.dto.PlaylistCreateRequest;
import com.fantasy.library.dto.PlaylistUpdateRequest;
import com.fantasy.library.dto.PlaylistVO;
import com.fantasy.library.entity.Playlist;
import com.fantasy.library.entity.PlaylistSong;
import com.fantasy.library.mapper.PlaylistMapper;
import com.fantasy.library.mapper.PlaylistSongMapper;
import com.fantasy.library.service.PlaylistService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlaylistServiceImpl implements PlaylistService {

    private final PlaylistMapper playlistMapper;
    private final PlaylistSongMapper playlistSongMapper;
    private final MusicGateway musicGateway;

    @Value("${fantasy.library.max-playlists:50}")
    private int maxPlaylists;

    @Value("${fantasy.library.max-songs-per-playlist:500}")
    private int maxSongsPerPlaylist;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PlaylistVO create(Long userId, PlaylistCreateRequest request) {
        long count = playlistMapper.selectCount(new LambdaQueryWrapper<Playlist>().eq(Playlist::getUserId, userId));
        if (count >= maxPlaylists) {
            throw BizException.of(ErrorCode.PLAYLIST_LIMIT);
        }
        Playlist playlist = new Playlist();
        playlist.setUserId(userId);
        playlist.setName(request.getName().trim());
        playlist.setDescription(request.getDescription());
        playlist.setIsPublic(request.getIsPublic() == null || request.getIsPublic());
        playlist.setSongCount(0);
        playlist.setPlayCount(0L);
        playlistMapper.insert(playlist);
        return toVO(playlist, null);
    }

    @Override
    public List<PlaylistVO> list(Long userId) {
        List<Playlist> playlists = playlistMapper.selectList(new LambdaQueryWrapper<Playlist>()
                .eq(Playlist::getUserId, userId)
                .orderByDesc(Playlist::getUpdateTime));
        if (playlists.isEmpty()) {
            return List.of();
        }
        List<PlaylistVO> vos = playlists.stream().map(p -> toVO(p, null)).collect(Collectors.toList());
        fillCovers(vos);
        return vos;
    }

    @Override
    public PlaylistVO detail(Long userId, Long playlistId) {
        Playlist playlist = requirePlaylist(userId, playlistId, false);
        PlaylistVO vo = toVO(playlist, null);
        fillCovers(List.of(vo));
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PlaylistVO update(Long userId, Long playlistId, PlaylistUpdateRequest request) {
        Playlist playlist = requirePlaylist(userId, playlistId, true);
        Playlist update = new Playlist();
        update.setId(playlistId);
        if (StringUtils.hasText(request.getName())) {
            update.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            update.setDescription(request.getDescription().trim());
        }
        if (request.getIsPublic() != null) {
            update.setIsPublic(request.getIsPublic());
        }
        if (request.getCoverUrl() != null) {
            update.setCoverUrl(request.getCoverUrl().trim());
        }
        playlistMapper.updateById(update);
        return detail(userId, playlistId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long userId, Long playlistId) {
        requirePlaylist(userId, playlistId, true);
        playlistSongMapper.delete(new LambdaQueryWrapper<PlaylistSong>()
                .eq(PlaylistSong::getPlaylistId, playlistId));
        playlistMapper.deleteById(playlistId);
        log.info("[歌单删除] userId={} playlistId={}", userId, playlistId);
    }

    @Override
    public List<SongVO> songs(Long userId, Long playlistId) {
        requirePlaylist(userId, playlistId, false);
        List<PlaylistSong> relations = playlistSongMapper.selectList(new LambdaQueryWrapper<PlaylistSong>()
                .eq(PlaylistSong::getPlaylistId, playlistId)
                .orderByAsc(PlaylistSong::getSortOrder)
                .orderByAsc(PlaylistSong::getId));
        List<Long> songIds = relations.stream().map(PlaylistSong::getSongId).toList();
        return musicGateway.songs(songIds);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int addSongs(Long userId, Long playlistId, List<Long> songIds) {
        Playlist playlist = requirePlaylist(userId, playlistId, true);
        List<Long> distinctIds = songIds.stream().distinct().toList();
        List<SongVO> existingSongs = musicGateway.songs(distinctIds);
        if (existingSongs.isEmpty()) {
            throw BizException.of(ErrorCode.SONG_NOT_FOUND);
        }
        Set<Long> existIds = playlistSongMapper.selectList(new LambdaQueryWrapper<PlaylistSong>()
                        .eq(PlaylistSong::getPlaylistId, playlistId))
                .stream().map(PlaylistSong::getSongId).collect(Collectors.toCollection(HashSet::new));

        int currentCount = playlist.getSongCount() == null ? 0 : playlist.getSongCount();
        List<PlaylistSong> toInsert = new ArrayList<>();
        int sort = currentCount;
        for (SongVO song : existingSongs) {
            if (existIds.contains(song.getId())) {
                continue;
            }
            if (currentCount + toInsert.size() >= maxSongsPerPlaylist) {
                throw BizException.of(ErrorCode.PLAYLIST_SONG_LIMIT);
            }
            PlaylistSong relation = new PlaylistSong();
            relation.setPlaylistId(playlistId);
            relation.setSongId(song.getId());
            relation.setSortOrder(++sort);
            toInsert.add(relation);
        }
        if (toInsert.isEmpty()) {
            return 0;
        }
        toInsert.forEach(playlistSongMapper::insert);
        Playlist update = new Playlist();
        update.setId(playlistId);
        update.setSongCount(currentCount + toInsert.size());
        playlistMapper.updateById(update);
        return toInsert.size();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeSong(Long userId, Long playlistId, Long songId) {
        requirePlaylist(userId, playlistId, true);
        int deleted = playlistSongMapper.delete(new LambdaQueryWrapper<PlaylistSong>()
                .eq(PlaylistSong::getPlaylistId, playlistId)
                .eq(PlaylistSong::getSongId, songId));
        if (deleted > 0) {
            Playlist playlist = playlistMapper.selectById(playlistId);
            Playlist update = new Playlist();
            update.setId(playlistId);
            update.setSongCount(Math.max((playlist.getSongCount() == null ? 0 : playlist.getSongCount()) - deleted, 0));
            playlistMapper.updateById(update);
        }
    }

    // ---------------------------------------------------------------- 私有方法

    private Playlist requirePlaylist(Long userId, Long playlistId, boolean requireOwner) {
        Playlist playlist = playlistMapper.selectById(playlistId);
        if (playlist == null) {
            throw BizException.of(ErrorCode.PLAYLIST_NOT_FOUND);
        }
        if (requireOwner && !playlist.getUserId().equals(userId)) {
            throw BizException.of(ErrorCode.PLAYLIST_NOT_OWNER);
        }
        if (!requireOwner && !Boolean.TRUE.equals(playlist.getIsPublic()) && !playlist.getUserId().equals(userId)) {
            throw BizException.of(ErrorCode.FORBIDDEN);
        }
        return playlist;
    }

    /** 用歌单第一首歌的封面作为默认封面 */
    private void fillCovers(List<PlaylistVO> vos) {
        List<Long> firstSongIds = vos.stream()
                .filter(vo -> !StringUtils.hasText(vo.getCoverUrl()) && vo.getSongCount() != null && vo.getSongCount() > 0)
                .map(PlaylistVO::getId)
                .toList();
        if (firstSongIds.isEmpty()) {
            return;
        }
        Map<Long, Long> playlistFirstSong = new HashMap<>();
        for (Long playlistId : firstSongIds) {
            List<PlaylistSong> relations = playlistSongMapper.selectList(new LambdaQueryWrapper<PlaylistSong>()
                    .eq(PlaylistSong::getPlaylistId, playlistId)
                    .orderByAsc(PlaylistSong::getSortOrder)
                    .last("limit 1"));
            if (!relations.isEmpty()) {
                playlistFirstSong.put(playlistId, relations.get(0).getSongId());
            }
        }
        if (playlistFirstSong.isEmpty()) {
            return;
        }
        // 注意：多个歌单的「首曲」可能是同一首歌（例如两个歌单都放了 songId=1），
        // 直接 toMap 会抛 IllegalStateException: Duplicate key，这里先去重并带合并函数兜底
        List<Long> firstSongIdList = playlistFirstSong.values().stream().distinct().toList();
        Map<Long, SongVO> songMap = musicGateway.songs(new ArrayList<>(firstSongIdList)).stream()
                .collect(Collectors.toMap(SongVO::getId, Function.identity(), (a, b) -> a));
        for (PlaylistVO vo : vos) {
            Long songId = playlistFirstSong.get(vo.getId());
            SongVO song = songId == null ? null : songMap.get(songId);
            if (song != null && StringUtils.hasText(song.getCoverUrl())) {
                vo.setCoverUrl(song.getCoverUrl());
            }
        }
    }

    private PlaylistVO toVO(Playlist playlist, String coverUrl) {
        PlaylistVO vo = new PlaylistVO();
        BeanUtils.copyProperties(playlist, vo);
        if (StringUtils.hasText(coverUrl)) {
            vo.setCoverUrl(coverUrl);
        }
        return vo;
    }
}
