package com.fantasy.music.controller;

import com.fantasy.common.model.ArtistVO;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.AlbumDetail;
import com.fantasy.music.dto.ArtistDetail;
import com.fantasy.music.dto.FollowResult;
import com.fantasy.music.dto.HomeResponse;
import com.fantasy.music.dto.SearchResult;
import com.fantasy.music.service.MusicService;
import com.fantasy.music.service.SingerFollowService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 曲库接口：首页聚合、歌曲、搜索、歌手、专辑、歌词
 */
@RestController
@RequestMapping("/api/music")
@RequiredArgsConstructor
public class MusicController {

    private final MusicService musicService;
    private final SingerFollowService followService;

    @GetMapping("/home")
    public Result<HomeResponse> home() {
        return Result.success(musicService.home());
    }

    @GetMapping("/songs")
    public Result<PageResult<SongVO>> songs(@RequestParam(required = false) String genre,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return Result.success(musicService.songs(genre, page, size));
    }

    @GetMapping("/songs/{id}")
    public Result<SongVO> song(@PathVariable Long id) {
        return Result.success(musicService.song(id));
    }

    @PostMapping("/songs/batch")
    public Result<List<SongVO>> songsBatch(@RequestBody BatchRequest request) {
        return Result.success(musicService.songsByIds(request.getIds()));
    }

    // SVC-02：标签 / 曲风分类检索（新增接口，不影响原有 /search 与 /songs 行为）
    @GetMapping("/songs/by-tag")
    public Result<List<SongVO>> songsByTag(@RequestParam String tag,
                                           @RequestParam(defaultValue = "30") int limit) {
        return Result.success(musicService.songsByTag(tag, limit));
    }

    @GetMapping("/songs/by-category")
    public Result<List<SongVO>> songsByCategory(@RequestParam String name,
                                                @RequestParam(defaultValue = "30") int limit) {
        return Result.success(musicService.songsByCategory(name, limit));
    }

    @GetMapping("/songs/{id}/lyric")
    public Result<Map<String, Object>> lyric(@PathVariable Long id) {
        SongVO song = musicService.song(id);
        return Result.success(Map.of(
                "songId", id,
                "title", song.getTitle(),
                "lyric", musicService.lyric(id)
        ));
    }

    @GetMapping("/songs/{id}/related")
    public Result<List<SongVO>> related(@PathVariable Long id,
                                        @RequestParam(defaultValue = "8") int limit) {
        return Result.success(musicService.relatedSongs(id, limit));
    }

    @PostMapping("/songs/{id}/play")
    public Result<Map<String, Object>> play(@PathVariable Long id) {
        // 播放权益判定：VIP 专属歌曲对非 VIP 签发 30 秒试听片段
        return Result.success(musicService.playWithRights(id, UserContext.getUserId()));
    }

    /** 试听（SRS PLAY-03）：签发短时试听凭证，每日 5 次，试听不计播放量 */
    @PostMapping("/songs/{id}/preview")
    public Result<Map<String, Object>> preview(@PathVariable Long id) {
        return Result.success(musicService.previewPlay(id, UserContext.getUserId()));
    }

    /** 播放流水上报（SRS PLAY-02）：提交实际播放秒数，判定是否构成有效播放（≥30%） */
    @PostMapping("/songs/{id}/play-record")
    public Result<Map<String, Object>> playRecord(@PathVariable Long id,
                                                  @RequestParam(defaultValue = "0") Integer playedSeconds,
                                                  @RequestParam(defaultValue = "false") Boolean preview) {
        return Result.success(musicService.reportPlayRecord(id, UserContext.getUserId(), playedSeconds, preview));
    }

    @GetMapping("/recommend/hot")
    public Result<List<SongVO>> hot(@RequestParam(defaultValue = "12") int limit) {
        return Result.success(musicService.hotSongs(limit));
    }

    @GetMapping("/recommend/new")
    public Result<List<SongVO>> newSongs(@RequestParam(defaultValue = "12") int limit) {
        return Result.success(musicService.newSongs(limit));
    }

    @GetMapping("/search")
    public Result<SearchResult> search(@RequestParam String keyword,
                                       @RequestParam(defaultValue = "all") String type,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "20") int size,
                                       @RequestParam(required = false) String language,
                                       @RequestParam(required = false) Integer songLevel,
                                       @RequestParam(required = false) String sortType) {
        return Result.success(musicService.search(keyword, type, page, size,
                language, songLevel, sortType, UserContext.getUserId()));
    }

    @GetMapping("/search/hot-keywords")
    public Result<List<String>> hotKeywords() {
        return Result.success(musicService.hotKeywords());
    }

    @GetMapping("/search/suggest")
    public Result<List<String>> suggest(@RequestParam String keyword) {
        return Result.success(musicService.suggest(keyword));
    }

    @GetMapping("/genres")
    public Result<List<String>> genres() {
        return Result.success(musicService.home().getGenres());
    }

    @GetMapping("/artists")
    public Result<List<ArtistVO>> artists(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int size,
                                          @RequestParam(required = false) String genre) {
        return Result.success(musicService.artists(page, size, genre));
    }

    /**
     * 某人关注的歌手（不传 userId 就是自己）：个人中心「关注」里和用户列表一起展示。
     *
     * <p>放在 {@code /artists/{id}} 前面：静态路径比模板路径更具体，不会被当成 id。</p>
     */
    @GetMapping("/artists/following")
    public Result<List<ArtistVO>> followingArtists(@RequestParam(required = false) Long userId) {
        return Result.success(followService.followingArtists(
                userId != null && userId > 0 ? userId : UserContext.getUserId()));
    }

    @GetMapping("/artists/{id}")
    public Result<ArtistDetail> artist(@PathVariable Long id) {
        ArtistDetail detail = musicService.artistDetail(id);
        // 公开接口带 token 时网关会转发身份，这里才能判断「我」是否已关注
        detail.setFollowing(followService.isFollowing(id, UserContext.getUserId()));
        return Result.success(detail);
    }

    /** 关注歌手：登录后调用，幂等 */
    @PostMapping("/artists/{id}/follow")
    public Result<FollowResult> followArtist(@PathVariable Long id) {
        return Result.success(followService.follow(id, UserContext.getUserId()));
    }

    /** 取关歌手：登录后调用，幂等 */
    @DeleteMapping("/artists/{id}/follow")
    public Result<FollowResult> unfollowArtist(@PathVariable Long id) {
        return Result.success(followService.unfollow(id, UserContext.getUserId()));
    }

    @GetMapping("/albums/{id}")
    public Result<AlbumDetail> album(@PathVariable Long id) {
        return Result.success(musicService.albumDetail(id));
    }

    @Data
    public static class BatchRequest {
        private List<Long> ids;
    }
}
