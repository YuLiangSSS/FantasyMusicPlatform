package com.fantasy.music.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.AdminSongVO;
import com.fantasy.music.dto.AlbumSaveRequest;
import com.fantasy.music.dto.CategorySaveRequest;
import com.fantasy.music.dto.ReviewRequest;
import com.fantasy.music.dto.SingerSaveRequest;
import com.fantasy.music.dto.SongAdminVO;
import com.fantasy.music.dto.SongSaveRequest;
import com.fantasy.music.entity.MusicAlbum;
import com.fantasy.music.entity.MusicCategory;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.MusicSongAudit;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.entity.SongAiAudit;
import com.fantasy.music.service.CatalogAdminService;
import com.fantasy.music.service.SongAiAuditService;
import jakarta.validation.Valid;
import lombok.Data;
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
 * 曲库后台维护接口（SVC-02）。
 *
 * <p>全部要求管理员身份（{@link UserContext#isAdmin()}），路径在 {@code /api/music/admin/**}，
 * 走网关既有的 {@code /api/music/**} 路由，不需要改网关配置。</p>
 */
@RestController
@RequestMapping("/api/music/admin")
@RequiredArgsConstructor
public class MusicAdminController {

    private final CatalogAdminService catalogAdminService;
    private final SongAiAuditService songAiAuditService;

    // ---------------------------------------------------------------- 歌曲

    @GetMapping("/songs")
    public Result<PageResult<AdminSongVO>> songs(@RequestParam(required = false) String keyword,
                                               @RequestParam(required = false) String reviewStatus,
                                               @RequestParam(required = false) String publishStatus,
                                               @RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        requireAdmin();
        return Result.success(catalogAdminService.pageSongs(keyword, reviewStatus, publishStatus, page, size));
    }

    @GetMapping("/songs/{id}")
    public Result<SongAdminVO> song(@PathVariable Long id) {
        requireAdmin();
        return Result.success(catalogAdminService.detail(id));
    }

    @PostMapping("/songs")
    public Result<MusicSong> createSong(@Valid @RequestBody SongSaveRequest request) {
        requireAdmin();
        return Result.success("歌曲草稿已创建", catalogAdminService.create(request));
    }

    @PutMapping("/songs/{id}")
    public Result<MusicSong> updateSong(@PathVariable Long id, @Valid @RequestBody SongSaveRequest request) {
        requireAdmin();
        return Result.success("歌曲已更新", catalogAdminService.update(id, request));
    }

    @DeleteMapping("/songs/{id}")
    public Result<Void> deleteSong(@PathVariable Long id) {
        requireAdmin();
        catalogAdminService.delete(id);
        return Result.success("歌曲已删除", null);
    }

    // ---------------------------------------------------------------- 审核 / 发布

    @PostMapping("/songs/{id}/submit")
    public Result<MusicSong> submit(@PathVariable Long id) {
        requireAdmin();
        return Result.success("已提交审核", catalogAdminService.submit(id));
    }

    @PostMapping("/songs/{id}/approve")
    public Result<MusicSong> approve(@PathVariable Long id, @RequestBody(required = false) ReviewRequest request) {
        requireAdmin();
        return Result.success("审核通过并已发布上线", catalogAdminService.approve(id, remarkOf(request)));
    }

    @PostMapping("/songs/{id}/reject")
    public Result<MusicSong> reject(@PathVariable Long id, @RequestBody(required = false) ReviewRequest request) {
        requireAdmin();
        return Result.success("已驳回", catalogAdminService.reject(id, remarkOf(request)));
    }

    @PostMapping("/songs/{id}/publish")
    public Result<MusicSong> publish(@PathVariable Long id) {
        requireAdmin();
        return Result.success("已发布上线", catalogAdminService.publish(id));
    }

    @PostMapping("/songs/{id}/unpublish")
    public Result<MusicSong> unpublish(@PathVariable Long id, @RequestBody(required = false) ReviewRequest request) {
        requireAdmin();
        return Result.success("已下架", catalogAdminService.unpublish(id, remarkOf(request)));
    }

    /** 冻结歌曲（SRS ADM-02）：从曲库与检索中移除，冻结记录写入审核流水 */
    @PostMapping("/songs/{id}/freeze")
    public Result<MusicSong> freeze(@PathVariable Long id, @RequestBody(required = false) ReviewRequest request) {
        requireAdmin();
        return Result.success("歌曲已冻结", catalogAdminService.freeze(id, remarkOf(request)));
    }

    /** 解冻歌曲（SRS ADM-02）：已发布作品解冻后重新写入曲库读模型 */
    @PostMapping("/songs/{id}/unfreeze")
    public Result<MusicSong> unfreeze(@PathVariable Long id) {
        requireAdmin();
        return Result.success("歌曲已解冻", catalogAdminService.unfreeze(id));
    }

    @GetMapping("/songs/{id}/audits")
    public Result<List<MusicSongAudit>> audits(@PathVariable Long id) {
        requireAdmin();
        return Result.success(catalogAdminService.audits(id));
    }

    /** AI 自动审核记录（音乐人提交审核时生成），平台只看记录和结果 */
    @GetMapping("/songs/{id}/ai-audits")
    public Result<List<SongAiAudit>> aiAudits(@PathVariable Long id) {
        requireAdmin();
        return Result.success(songAiAuditService.bySong(id));
    }
    // ---------------------------------------------------------------- 标签

    @GetMapping("/tags")
    public Result<List<String>> tags() {
        requireAdmin();
        return Result.success(catalogAdminService.allTags());
    }

    @GetMapping("/songs/{id}/tags")
    public Result<List<String>> songTags(@PathVariable Long id) {
        requireAdmin();
        return Result.success(catalogAdminService.songTags(id));
    }

    @PutMapping("/songs/{id}/tags")
    public Result<List<String>> setTags(@PathVariable Long id, @RequestBody TagsRequest request) {
        requireAdmin();
        return Result.success("标签已更新", catalogAdminService.setTags(id, request.getTags()));
    }

    @GetMapping("/songs/by-tag")
    public Result<List<MusicSong>> songsByTag(@RequestParam String tag,
                                              @RequestParam(defaultValue = "30") int limit) {
        requireAdmin();
        return Result.success(catalogAdminService.songsByTag(tag, limit));
    }

    // ---------------------------------------------------------------- 曲风分类

    @GetMapping("/categories")
    public Result<List<MusicCategory>> categories() {
        requireAdmin();
        return Result.success(catalogAdminService.categories());
    }

    @PostMapping("/categories")
    public Result<MusicCategory> createCategory(@Valid @RequestBody CategorySaveRequest request) {
        requireAdmin();
        return Result.success("分类已创建", catalogAdminService.saveCategory(null, request));
    }

    @PutMapping("/categories/{id}")
    public Result<MusicCategory> updateCategory(@PathVariable Long id,
                                                @Valid @RequestBody CategorySaveRequest request) {
        requireAdmin();
        return Result.success("分类已更新", catalogAdminService.saveCategory(id, request));
    }

    @DeleteMapping("/categories/{id}")
    public Result<Void> deleteCategory(@PathVariable Long id) {
        requireAdmin();
        catalogAdminService.deleteCategory(id);
        return Result.success("分类已删除", null);
    }

    // ---------------------------------------------------------------- 歌手

    @GetMapping("/singers")
    public Result<List<SingerInfo>> singers(@RequestParam(required = false) String keyword) {
        requireAdmin();
        return Result.success(catalogAdminService.singers(keyword));
    }

    @PostMapping("/singers")
    public Result<SingerInfo> createSinger(@Valid @RequestBody SingerSaveRequest request) {
        requireAdmin();
        return Result.success("歌手已创建", catalogAdminService.saveSinger(null, request));
    }

    @PutMapping("/singers/{id}")
    public Result<SingerInfo> updateSinger(@PathVariable Long id, @Valid @RequestBody SingerSaveRequest request) {
        requireAdmin();
        return Result.success("歌手已更新", catalogAdminService.saveSinger(id, request));
    }

    @DeleteMapping("/singers/{id}")
    public Result<Void> deleteSinger(@PathVariable Long id) {
        requireAdmin();
        catalogAdminService.deleteSinger(id);
        return Result.success("歌手已删除", null);
    }

    // ---------------------------------------------------------------- 专辑

    @GetMapping("/albums")
    public Result<List<MusicAlbum>> albums(@RequestParam(required = false) String keyword) {
        requireAdmin();
        return Result.success(catalogAdminService.albums(keyword));
    }

    @PostMapping("/albums")
    public Result<MusicAlbum> createAlbum(@Valid @RequestBody AlbumSaveRequest request) {
        requireAdmin();
        return Result.success("专辑已创建", catalogAdminService.saveAlbum(null, request));
    }

    @PutMapping("/albums/{id}")
    public Result<MusicAlbum> updateAlbum(@PathVariable Long id, @Valid @RequestBody AlbumSaveRequest request) {
        requireAdmin();
        return Result.success("专辑已更新", catalogAdminService.saveAlbum(id, request));
    }

    @DeleteMapping("/albums/{id}")
    public Result<Void> deleteAlbum(@PathVariable Long id) {
        requireAdmin();
        catalogAdminService.deleteAlbum(id);
        return Result.success("专辑已删除", null);
    }

    @PostMapping("/albums/{id}/publish")
    public Result<MusicAlbum> publishAlbum(@PathVariable Long id) {
        requireAdmin();
        return Result.success("专辑已上架", catalogAdminService.publishAlbum(id));
    }

    @PostMapping("/albums/{id}/unpublish")
    public Result<MusicAlbum> unpublishAlbum(@PathVariable Long id) {
        requireAdmin();
        return Result.success("专辑已下架", catalogAdminService.unpublishAlbum(id));
    }

    // ---------------------------------------------------------------- 后台检索

    @GetMapping("/search")
    public Result<List<MusicSong>> search(@RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) String tag,
                                          @RequestParam(required = false) Long categoryId,
                                          @RequestParam(defaultValue = "30") int limit) {
        requireAdmin();
        return Result.success(catalogAdminService.search(keyword, tag, categoryId, limit));
    }

    // ---------------------------------------------------------------- 索引重建 / 全局审核流水

    /** 按 MySQL 现状重建 Redis 曲库索引（Redis 丢数据后的兜底） */
    @PostMapping("/index/rebuild")
    public Result<Map<String, Object>> rebuildIndex() {
        requireAdmin();
        return Result.success("曲库索引已重建", catalogAdminService.rebuildIndex());
    }

    @GetMapping("/audits")
    public Result<PageResult<MusicSongAudit>> audits(@RequestParam(required = false) String action,
                                                     @RequestParam(required = false) Long songId,
                                                     @RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        requireAdmin();
        return Result.success(catalogAdminService.pageAudits(action, songId, page, size));
    }

    // ---------------------------------------------------------------- 内部

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw BizException.of(ErrorCode.FORBIDDEN);
        }
    }

    private String remarkOf(ReviewRequest request) {
        return request == null ? null : request.getRemark();
    }

    @Data
    public static class TagsRequest {
        private List<String> tags;
    }
}
