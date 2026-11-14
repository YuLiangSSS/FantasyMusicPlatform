package com.fantasy.music.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.music.dto.CreatorProfileRequest;
import com.fantasy.music.dto.SongSaveRequest;
import com.fantasy.music.entity.MusicSong;
import com.fantasy.music.entity.SingerInfo;
import com.fantasy.music.service.CreatorService;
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
 * 创作者中心（SVC-02，需求说明书 2.9 CRE-01~03）。
 *
 * <p>歌手就是平台用户：这里的每个接口都用 {@code UserContext.requireUserId()} 定位「我的」歌手资料，
 * 不接受前端传 singerId，避免越权查看或改动他人作品。</p>
 */
@RestController
@RequestMapping("/api/music/creator")
@RequiredArgsConstructor
public class CreatorController {

    private final CreatorService creatorService;

    /** 数据看板：未开通音乐人身份时返回 { enrolled: false }；days=7/30/90 */
    @GetMapping("/dashboard")
    public Result<Map<String, Object>> dashboard(@RequestParam(defaultValue = "7") int days) {
        return Result.success(creatorService.dashboard(UserContext.requireUserId(), days));
    }

    /** 我的歌曲（含审核 / 发布状态） */
    @GetMapping("/songs")
    public Result<List<MusicSong>> songs() {
        return Result.success(creatorService.mySongs(UserContext.requireUserId()));
    }

    /** 开通音乐人身份（建歌手资料 + 升级 ARTIST 角色） */
    @PostMapping("/apply")
    public Result<SingerInfo> apply(@Valid @RequestBody CreatorProfileRequest request) {
        return Result.success("音乐人身份已开通", creatorService.apply(UserContext.requireUserId(), request));
    }

    /** 维护自己的歌手资料 */
    @PutMapping("/profile")
    public Result<SingerInfo> updateProfile(@Valid @RequestBody CreatorProfileRequest request) {
        return Result.success("歌手资料已更新", creatorService.updateProfile(UserContext.requireUserId(), request));
    }

    /** 发布新歌草稿（歌手只能以自己的身份创建） */
    @PostMapping("/songs")
    public Result<MusicSong> createSong(@Valid @RequestBody SongSaveRequest request) {
        return Result.success("歌曲草稿已创建，可提交审核", creatorService.createSong(UserContext.requireUserId(), request));
    }

    /** 编辑自己的歌曲（会回到草稿态，需要重新提交审核） */
    @PutMapping("/songs/{id}")
    public Result<MusicSong> updateSong(@PathVariable Long id, @Valid @RequestBody SongSaveRequest request) {
        return Result.success("歌曲已更新，请重新提交审核", creatorService.updateSong(UserContext.requireUserId(), id, request));
    }

    /** 提交审核（AI 自动审核：通过即发布，违规自动打回并通知音乐人） */
    @PostMapping("/songs/{id}/submit")
    public Result<MusicSong> submitSong(@PathVariable Long id) {
        return Result.success("已提交 AI 审核", creatorService.submitSong(UserContext.requireUserId(), id));
    }

    /** 删除自己的作品（已发布的会同时从曲库与检索中移除） */
    @DeleteMapping("/songs/{id}")
    public Result<Void> deleteSong(@PathVariable Long id) {
        creatorService.deleteSong(UserContext.requireUserId(), id);
        return Result.success("作品已删除", null);
    }

    /** 下架自己的作品（保留审核通过状态，可重新上架） */
    @PostMapping("/songs/{id}/offline")
    public Result<MusicSong> offlineSong(@PathVariable Long id) {
        return Result.success("作品已下架", creatorService.offlineSong(UserContext.requireUserId(), id));
    }

    /** 重新上架自己的作品（需审核通过且当前为下架状态） */
    @PostMapping("/songs/{id}/online")
    public Result<MusicSong> onlineSong(@PathVariable Long id) {
        return Result.success("作品已重新上架", creatorService.onlineSong(UserContext.requireUserId(), id));
    }
}
