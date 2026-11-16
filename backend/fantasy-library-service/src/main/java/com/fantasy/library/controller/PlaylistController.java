package com.fantasy.library.controller;

import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.dto.PlaylistCreateRequest;
import com.fantasy.library.dto.PlaylistFavoriteState;
import com.fantasy.library.dto.PlaylistUpdateRequest;
import com.fantasy.library.dto.PlaylistVO;
import com.fantasy.library.dto.SongIdsRequest;
import com.fantasy.library.service.PlaylistService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 歌单管理接口
 */
@RestController
@RequestMapping("/api/library/playlists")
@RequiredArgsConstructor
public class PlaylistController {

    private final PlaylistService playlistService;

    @PostMapping
    public Result<PlaylistVO> create(@Valid @RequestBody PlaylistCreateRequest request) {
        return Result.success("歌单创建成功", playlistService.create(UserContext.requireUserId(), request));
    }

    @GetMapping
    public Result<List<PlaylistVO>> list() {
        return Result.success(playlistService.list(UserContext.requireUserId()));
    }

    @GetMapping("/{id}")
    public Result<PlaylistVO> detail(@PathVariable Long id) {
        return Result.success(playlistService.detail(UserContext.requireUserId(), id));
    }

    @PutMapping("/{id}")
    public Result<PlaylistVO> update(@PathVariable Long id, @Valid @RequestBody PlaylistUpdateRequest request) {
        return Result.success("歌单已更新", playlistService.update(UserContext.requireUserId(), id, request));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        playlistService.delete(UserContext.requireUserId(), id);
        return Result.success("歌单已删除", null);
    }

    @GetMapping("/{id}/songs")
    public Result<List<SongVO>> songs(@PathVariable Long id) {
        return Result.success(playlistService.songs(UserContext.requireUserId(), id));
    }

    @PostMapping("/{id}/songs")
    public Result<Map<String, Object>> addSongs(@PathVariable Long id,
                                                @Valid @RequestBody SongIdsRequest request) {
        int added = playlistService.addSongs(UserContext.requireUserId(), id, request.getSongIds());
        return Result.success(added > 0 ? "已添加到歌单" : "歌曲已在该歌单中",
                Map.of("added", added));
    }

    /** 批量导入歌曲（SRS PL-04）：粘贴逗号/换行分隔的歌曲ID列表 */
    @PostMapping("/{id}/import")
    public Result<Map<String, Object>> importSongs(@PathVariable Long id,
                                                   @RequestBody Map<String, String> body) {
        String text = body == null ? null : body.get("text");
        int added = playlistService.importSongs(UserContext.requireUserId(), id, text);
        return Result.success(added > 0 ? "已导入 " + added + " 首歌曲" : "歌曲已在该歌单中",
                Map.of("added", added));
    }

    @DeleteMapping("/{id}/songs/{songId}")
    public Result<Void> removeSong(@PathVariable Long id, @PathVariable Long songId) {
        playlistService.removeSong(UserContext.requireUserId(), id, songId);
        return Result.success("已移出歌单", null);
    }

    // ---------------------------------------------------------------- SVC-04 歌单收藏

    @PostMapping("/{id}/favorite")
    public Result<PlaylistFavoriteState> favorite(@PathVariable Long id) {
        PlaylistFavoriteState state = playlistService.favorite(UserContext.requireUserId(), id);
        return Result.success("已收藏歌单", state);
    }

    @DeleteMapping("/{id}/favorite")
    public Result<PlaylistFavoriteState> unfavorite(@PathVariable Long id) {
        PlaylistFavoriteState state = playlistService.unfavorite(UserContext.requireUserId(), id);
        return Result.success("已取消收藏", state);
    }

    @GetMapping("/{id}/favorite")
    public Result<PlaylistFavoriteState> favoriteState(@PathVariable Long id) {
        return Result.success(playlistService.favoriteState(UserContext.requireUserId(), id));
    }

    @GetMapping("/favorites")
    public Result<List<PlaylistVO>> favorites() {
        return Result.success(playlistService.favorites(UserContext.requireUserId()));
    }

    // ---------------------------------------------------------------- SVC-04 公开歌单 / 播放数

    @GetMapping("/public")
    public Result<PageResult<PlaylistVO>> publicList(@RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "12") int size) {
        return Result.success(playlistService.listPublic(page, size, UserContext.getUserId()));
    }

    @PostMapping("/{id}/play")
    public Result<Map<String, Object>> play(@PathVariable Long id) {
        long playCount = playlistService.recordPlay(UserContext.requireUserId(), id);
        return Result.success(Map.of("playlistId", id, "playCount", playCount));
    }

    // ---------------------------------------------------------------- SVC-04 歌单歌曲排序

    @PutMapping("/{id}/songs/order")
    public Result<Void> reorderSongs(@PathVariable Long id, @Valid @RequestBody SongIdsRequest request) {
        playlistService.reorderSongs(UserContext.requireUserId(), id, request.getSongIds());
        return Result.success("歌单顺序已更新", null);
    }
}
