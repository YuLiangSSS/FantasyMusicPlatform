package com.fantasy.library.service;

import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.library.dto.PlaylistCreateRequest;
import com.fantasy.library.dto.PlaylistFavoriteState;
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

    /**
     * 批量导入歌曲（SRS PL-04）：接受一段文本（每行/逗号分隔的歌曲ID），去重后加入歌单。
     *
     * @return 实际新增数量
     */
    int importSongs(Long userId, Long playlistId, String rawText);

    void removeSong(Long userId, Long playlistId, Long songId);

    // ---------------------------------------------------------------- SVC-04 歌单收藏
    /** 收藏歌单（幂等） */
    PlaylistFavoriteState favorite(Long userId, Long playlistId);

    /** 取消收藏（幂等） */
    PlaylistFavoriteState unfavorite(Long userId, Long playlistId);

    /** 查询当前用户对某个歌单的收藏状态与收藏总数 */
    PlaylistFavoriteState favoriteState(Long userId, Long playlistId);

    /** 我收藏的歌单列表（按收藏时间倒序） */
    List<PlaylistVO> favorites(Long userId);

    // ---------------------------------------------------------------- SVC-04 公开歌单 / 播放数

    /** 公开歌单分页列表（供「发现歌单」页签，收藏别人的歌单用）；currentUserId 为空时不过滤 */
    PageResult<PlaylistVO> listPublic(int page, int size, Long currentUserId);

    /** 播放歌单：play_count 原子自增，返回最新播放数 */
    long recordPlay(Long userId, Long playlistId);

    // ---------------------------------------------------------------- SVC-04 歌单歌曲排序
    /**
     * 重排歌单内的歌曲顺序。
     *
     * @param songIds 必须恰好是歌单当前全部歌曲（不允许缺漏/重复/外部歌曲）
     */
    void reorderSongs(Long userId, Long playlistId, List<Long> songIds);
}
