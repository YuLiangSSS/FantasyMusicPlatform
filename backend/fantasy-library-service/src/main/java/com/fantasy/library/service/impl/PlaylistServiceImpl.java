package com.fantasy.library.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fantasy.common.constant.RedisKeys;
import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.library.client.MusicGateway;
import com.fantasy.library.dto.PlaylistCreateRequest;
import com.fantasy.library.dto.PlaylistFavoriteState;
import com.fantasy.library.dto.PlaylistUpdateRequest;
import com.fantasy.library.dto.PlaylistVO;
import com.fantasy.library.entity.Playlist;
import com.fantasy.library.entity.PlaylistFavorite;
import com.fantasy.library.entity.PlaylistSong;
import com.fantasy.library.mapper.PlaylistFavoriteMapper;
import com.fantasy.library.mapper.PlaylistMapper;
import com.fantasy.library.mapper.PlaylistSongMapper;
import com.fantasy.library.service.PlaylistService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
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
    private final PlaylistFavoriteMapper playlistFavoriteMapper;
    private final MusicGateway musicGateway;
    private final StringRedisTemplate redisTemplate;

    @Value("${fantasy.library.max-playlists:100}")
    private int maxPlaylists;

    @Value("${fantasy.library.max-songs-per-playlist:1000}")
    private int maxSongsPerPlaylist;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PlaylistVO create(Long userId, PlaylistCreateRequest request) {
        long count = playlistMapper.selectCount(new LambdaQueryWrapper<Playlist>().eq(Playlist::getUserId, userId));
        if (count >= maxPlaylists) {
            throw BizException.of(ErrorCode.PLAYLIST_LIMIT);
        }
        String name = request.getName().trim();
        // PL-03：同一用户下歌单名称唯一
        if (playlistMapper.selectCount(new LambdaQueryWrapper<Playlist>()
                .eq(Playlist::getUserId, userId).eq(Playlist::getName, name)) > 0) {
            throw new BizException("已存在同名歌单，请换一个名称");
        }
        Playlist playlist = new Playlist();
        playlist.setUserId(userId);
        playlist.setName(name);
        playlist.setDescription(request.getDescription());
        playlist.setTags(joinTags(request.getTags()));
        if (StringUtils.hasText(request.getCoverUrl())) {
            playlist.setCoverUrl(request.getCoverUrl().trim());
        }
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
        // 收藏数统一用明细表实时统计，避免与冗余列不一致
        Map<Long, Long> favoriteCounts = countFavorites(vos.stream().map(PlaylistVO::getId).toList());
        for (PlaylistVO vo : vos) {
            vo.setFavoriteCount(favoriteCounts.getOrDefault(vo.getId(), 0L));
        }
        fillCovers(vos);
        return vos;
    }

    @Override
    public PlaylistVO detail(Long userId, Long playlistId) {
        Playlist playlist = requirePlaylist(userId, playlistId, false);
        PlaylistVO vo = toVO(playlist, null);
        // 详情页需要展示「我是否已收藏」与收藏总数
        vo.setFavorited(findFavorite(userId, playlistId) != null);
        vo.setFavoriteCount(countFavorite(playlistId));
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
            String name = request.getName().trim();
            if (!name.equals(playlist.getName()) && playlistMapper.selectCount(new LambdaQueryWrapper<Playlist>()
                    .eq(Playlist::getUserId, userId).eq(Playlist::getName, name).ne(Playlist::getId, playlistId)) > 0) {
                throw new BizException("已存在同名歌单，请换一个名称");
            }
            update.setName(name);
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
        if (request.getTags() != null) {
            update.setTags(joinTags(request.getTags()));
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
        // 原子自增：并发加歌时不会把别人的 +N 覆盖掉
        playlistMapper.adjustSongCount(playlistId, toInsert.size());
        return toInsert.size();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int importSongs(Long userId, Long playlistId, String rawText) {
        requirePlaylist(userId, playlistId, true);
        if (!StringUtils.hasText(rawText)) {
            throw BizException.of(ErrorCode.BAD_REQUEST);
        }
        List<Long> ids = new ArrayList<>();
        for (String token : rawText.split("[\\s,;，；]+")) {
            String t = token.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                ids.add(Long.parseLong(t));
            } catch (NumberFormatException ignore) {
                // 非数字 token 忽略（用户可能粘贴了多余文本）
            }
        }
        ids = ids.stream().distinct().toList();
        if (ids.isEmpty()) {
            throw new BizException("未识别到有效的歌曲ID");
        }
        return addSongs(userId, playlistId, ids);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeSong(Long userId, Long playlistId, Long songId) {
        requirePlaylist(userId, playlistId, true);
        int deleted = playlistSongMapper.delete(new LambdaQueryWrapper<PlaylistSong>()
                .eq(PlaylistSong::getPlaylistId, playlistId)
                .eq(PlaylistSong::getSongId, songId));
        if (deleted > 0) {
            // 原子自减（SQL 里用 GREATEST 兜住 0），避免并发删除时读-改-写互相覆盖
            playlistMapper.adjustSongCount(playlistId, -deleted);
        }
    }

    // ---------------------------------------------------------------- SVC-04 歌单收藏

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PlaylistFavoriteState favorite(Long userId, Long playlistId) {
        // false = 只要求「可见」：公开歌单谁都能收藏，私密歌单只有自己能收藏
        requirePlaylist(userId, playlistId, false);
        if (findFavorite(userId, playlistId) == null) {
            try {
                PlaylistFavorite favorite = new PlaylistFavorite();
                favorite.setUserId(userId);
                favorite.setPlaylistId(playlistId);
                playlistFavoriteMapper.insert(favorite);
                playlistMapper.adjustFavoriteCount(playlistId, 1);
            } catch (DuplicateKeyException e) {
                // 并发双击/超时重试：唯一键兜底，视为已收藏（幂等）
                log.warn("[歌单收藏] 并发重复收藏，按已收藏处理 userId={} playlistId={}", userId, playlistId);
            }
        }
        return stateOf(userId, playlistId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PlaylistFavoriteState unfavorite(Long userId, Long playlistId) {
        PlaylistFavorite exists = findFavorite(userId, playlistId);
        if (exists != null) {
            int deleted = playlistFavoriteMapper.deleteById(exists.getId());
            if (deleted > 0) {
                playlistMapper.adjustFavoriteCount(playlistId, -deleted);
            }
        }
        return stateOf(userId, playlistId);
    }

    @Override
    public PlaylistFavoriteState favoriteState(Long userId, Long playlistId) {
        return stateOf(userId, playlistId);
    }

    @Override
    public List<PlaylistVO> favorites(Long userId) {
        List<PlaylistFavorite> records = playlistFavoriteMapper.selectList(new LambdaQueryWrapper<PlaylistFavorite>()
                .eq(PlaylistFavorite::getUserId, userId)
                .orderByDesc(PlaylistFavorite::getCreateTime));
        if (records.isEmpty()) {
            return List.of();
        }
        // 按收藏时间倒序去重后取歌单
        List<Long> playlistIds = records.stream()
                .map(PlaylistFavorite::getPlaylistId)
                .distinct()
                .toList();
        Map<Long, Playlist> playlistMap = playlistMapper.selectBatchIds(playlistIds).stream()
                .collect(Collectors.toMap(Playlist::getId, Function.identity(), (a, b) -> a));
        Map<Long, Long> favoriteCounts = countFavorites(playlistIds);

        List<PlaylistVO> vos = new ArrayList<>();
        for (Long playlistId : playlistIds) {
            Playlist playlist = playlistMap.get(playlistId);
            if (playlist == null) {
                continue; // 歌单已删除
            }
            // 收藏后歌单转私密：只有本人还能看到
            if (!Boolean.TRUE.equals(playlist.getIsPublic()) && !playlist.getUserId().equals(userId)) {
                continue;
            }
            PlaylistVO vo = toVO(playlist, null);
            vo.setFavoriteCount(favoriteCounts.getOrDefault(playlistId, 0L));
            vo.setFavorited(true);
            vos.add(vo);
        }
        fillCovers(vos);
        return vos;
    }

    // ---------------------------------------------------------------- SVC-04 公开歌单 / 播放数

    @Override
    public PageResult<PlaylistVO> listPublic(int page, int size, Long currentUserId) {
        Page<Playlist> pageParam = new Page<>(Math.max(page, 1), Math.max(Math.min(size, 50), 1));
        LambdaQueryWrapper<Playlist> wrapper = new LambdaQueryWrapper<Playlist>()
                .eq(Playlist::getIsPublic, true);
        // 「发现歌单」不展示自己的歌单（自己的在「我的歌单」里）
        if (currentUserId != null) {
            wrapper.ne(Playlist::getUserId, currentUserId);
        }
        wrapper.orderByDesc(Playlist::getUpdateTime);
        Page<Playlist> result = playlistMapper.selectPage(pageParam, wrapper);
        List<PlaylistVO> vos = result.getRecords().stream()
                .map(p -> toVO(p, null))
                .collect(Collectors.toList());
        if (!vos.isEmpty()) {
            List<Long> ids = vos.stream().map(PlaylistVO::getId).toList();
            Map<Long, Long> favoriteCounts = countFavorites(ids);
            for (PlaylistVO vo : vos) {
                vo.setFavoriteCount(favoriteCounts.getOrDefault(vo.getId(), 0L));
            }
            fillCovers(vos);
        }
        return PageResult.of(vos, result.getTotal(), pageParam.getCurrent(), pageParam.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public long recordPlay(Long userId, Long playlistId) {
        Playlist playlist = requirePlaylist(userId, playlistId, false);
        // 播放防刷：同一用户 5 分钟内重复播放同一歌单只计一次
        Boolean first = redisTemplate.opsForValue().setIfAbsent(
                RedisKeys.playlistPlayDedup(userId, playlistId), "1", Duration.ofMinutes(5));
        if (Boolean.TRUE.equals(first)) {
            playlistMapper.adjustPlayCount(playlistId, 1);
            return (playlist.getPlayCount() == null ? 0L : playlist.getPlayCount()) + 1;
        }
        return playlist.getPlayCount() == null ? 0L : playlist.getPlayCount();
    }

    // ---------------------------------------------------------------- SVC-04 歌单歌曲排序

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reorderSongs(Long userId, Long playlistId, List<Long> songIds) {
        // 排序属于"编辑歌单"，只有创建者可以操作
        requirePlaylist(userId, playlistId, true);
        List<PlaylistSong> relations = playlistSongMapper.selectList(new LambdaQueryWrapper<PlaylistSong>()
                .eq(PlaylistSong::getPlaylistId, playlistId));
        Set<Long> currentIds = relations.stream().map(PlaylistSong::getSongId).collect(Collectors.toSet());
        List<Long> ordered = songIds.stream().distinct().toList();

        // 必须恰好是歌单当前全部歌曲：缺漏会导致剩余歌曲 sort_order 冲突/丢失，外部歌曲会串歌单
        if (ordered.size() != currentIds.size() || !currentIds.containsAll(ordered)) {
            throw BizException.of(ErrorCode.BAD_REQUEST);
        }

        // 一条 SQL 批量重写排序（原来逐条 UPDATE，500 首要 500 次往返）
        playlistSongMapper.reorder(playlistId, ordered);
        log.info("[歌单排序] userId={} playlistId={} size={}", userId, playlistId, ordered.size());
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
        vo.setTags(splitTags(playlist.getTags()));
        if (vo.getFavoriteCount() == null) {
            vo.setFavoriteCount(0L);
        }
        if (StringUtils.hasText(coverUrl)) {
            vo.setCoverUrl(coverUrl);
        }
        return vo;
    }

    /** 标签列表 → 逗号分隔字符串（去重、去空、最多 3 个、每个 ≤ 20 字） */
    private String joinTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        List<String> cleaned = new ArrayList<>();
        for (String t : tags) {
            if (!StringUtils.hasText(t)) {
                continue;
            }
            String v = t.trim();
            if (v.length() > 20) {
                v = v.substring(0, 20);
            }
            if (!cleaned.contains(v)) {
                cleaned.add(v);
            }
            if (cleaned.size() >= 3) {
                break;
            }
        }
        return cleaned.isEmpty() ? null : String.join(",", cleaned);
    }

    private List<String> splitTags(String tags) {
        if (!StringUtils.hasText(tags)) {
            return List.of();
        }
        return java.util.Arrays.stream(tags.split(","))
                .map(String::trim).filter(StringUtils::hasText).toList();
    }

    // ---------------------------------------------------------------- 收藏相关私有方法

    private PlaylistFavorite findFavorite(Long userId, Long playlistId) {
        return playlistFavoriteMapper.selectOne(new LambdaQueryWrapper<PlaylistFavorite>()
                .eq(PlaylistFavorite::getUserId, userId)
                .eq(PlaylistFavorite::getPlaylistId, playlistId)
                .last("limit 1"));
    }

    /** 收藏总数以明细表为准（列上的 favorite_count 只是冗余计数，用于列表展示） */
    private long countFavorite(Long playlistId) {
        return playlistFavoriteMapper.selectCount(new LambdaQueryWrapper<PlaylistFavorite>()
                .eq(PlaylistFavorite::getPlaylistId, playlistId));
    }

    /** 批量统计多个歌单的收藏数，避免收藏列表 N+1 查询 */
    private Map<Long, Long> countFavorites(List<Long> playlistIds) {
        Map<Long, Long> result = new HashMap<>();
        if (playlistIds.isEmpty()) {
            return result;
        }
        QueryWrapper<PlaylistFavorite> wrapper = new QueryWrapper<>();
        wrapper.select("playlist_id AS playlistId", "COUNT(*) AS cnt")
                .in("playlist_id", playlistIds)
                .groupBy("playlist_id");
        for (Map<String, Object> row : playlistFavoriteMapper.selectMaps(wrapper)) {
            Object id = row.get("playlistId");
            Object cnt = row.get("cnt");
            if (id instanceof Number && cnt instanceof Number) {
                result.put(((Number) id).longValue(), ((Number) cnt).longValue());
            }
        }
        return result;
    }

    private PlaylistFavoriteState stateOf(Long userId, Long playlistId) {
        boolean favorited = findFavorite(userId, playlistId) != null;
        return new PlaylistFavoriteState(favorited, countFavorite(playlistId));
    }
}
