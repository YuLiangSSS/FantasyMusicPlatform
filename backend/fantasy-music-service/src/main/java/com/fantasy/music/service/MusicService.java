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

    /**
     * 增强检索（SRS PLAY-01）：支持语种、曲目级别筛选与排序方式；排除当前用户的「不感兴趣」歌曲；
     * 返回结果带 playable 标记。
     *
     * @param language 语种（可空）
     * @param songLevel 曲目级别（可空，0/1/2/3）
     * @param sortType 排序：hot（默认，按播放量）/ new（按发行日期）/ default
     * @param userId 当前用户（可空，用于排除不感兴趣 + 计算 playable）
     */
    SearchResult search(String keyword, String type, int page, int size,
                        String language, Integer songLevel, String sortType, Long userId);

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

    /**
     * 试听（SRS PLAY-03）：签发短时试听凭证，每日最多 5 次；试听不计入播放量。
     *
     * @return { songId, preview, previewLimit, ticket, remaining }
     */
    Map<String, Object> previewPlay(Long id, Long userId);

    /**
     * 上报一次播放流水（SRS PLAY-02）：按播放秒数判定是否构成有效播放（≥30% 时长）。
     *
     * @param isPreview 是否为试听（试听不计播放量/收益）
     * @return { valid, playedSeconds, duration }
     */
    Map<String, Object> reportPlayRecord(Long id, Long userId, Integer playedSeconds, Boolean isPreview);

    // ---------------------------------------------------------------- SVC-02 标签 / 分类检索（新增，不影响原接口）

    /** 按标签取歌曲（标签存在 Redis 的 SongVO.tags 里） */
    List<SongVO> songsByTag(String tag, int limit);

    /** 按曲风分类取歌曲（分类名就是 Redis 的 genre 索引） */
    List<SongVO> songsByCategory(String categoryName, int limit);
}
