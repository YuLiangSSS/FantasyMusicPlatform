package com.fantasy.music.service;

import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.music.dto.AlbumDetail;
import com.fantasy.music.dto.ArtistDetail;
import com.fantasy.music.dto.HomeResponse;
import com.fantasy.music.dto.SearchResult;

import java.util.List;
import java.util.Map;

public interface MusicService {

    HomeResponse home();

    PageResult<SongVO> songs(String genre, int page, int size);

    SongVO song(Long id);

    List<SongVO> songsByIds(List<Long> ids);

    List<SongVO> hotSongs(int limit);

    List<SongVO> newSongs(int limit);

    List<SongVO> relatedSongs(Long id, int limit);

    SearchResult search(String keyword, String type, int page, int size);

    List<String> hotKeywords();

    List<String> suggest(String keyword);

    List<ArtistVO> artists(int page, int size, String genre);

    ArtistDetail artistDetail(Long id);

    AlbumDetail albumDetail(Long id);

    String lyric(Long id);

    /** 记录一次播放并按 SRS BR-15 做 5 分钟去重（userId 为空表示匿名，不去重） */
    long recordPlay(Long id, Long userId);

    /**
     * 播放上报 + 播放权益判定（SVC-03）：VIP 专属歌曲对非 VIP 用户签发 30 秒试听片段。
     *
     * @return { songId, playCount, vipOnly, preview, previewLimit }
     */
    Map<String, Object> playWithRights(Long id, Long userId);

    // ---------------------------------------------------------------- SVC-02 标签 / 分类检索（新增，不影响原接口）

    /** 按标签取歌曲（标签存在 Redis 的 SongVO.tags 里） */
    List<SongVO> songsByTag(String tag, int limit);

    /** 按曲风分类取歌曲（分类名就是 Redis 的 genre 索引） */
    List<SongVO> songsByCategory(String categoryName, int limit);
}
