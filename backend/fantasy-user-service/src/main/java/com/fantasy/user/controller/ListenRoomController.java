package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.service.ListenRoomService;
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
 * 一起听歌房间。
 *
 * <p>流程：房主创建房间拿到 6 位房间号 → 邀请好友（好友收到站内通知）→
 * 好友进来时房间内所有人看到「XXX 加入了房间」提示 → 房主换歌/播放暂停，成员跟随同步。</p>
 */
@RestController
@RequestMapping("/api/user/listen-room")
@RequiredArgsConstructor
public class ListenRoomController {

    private final ListenRoomService listenRoomService;

    /** 我当前所在的房间（没有返回 data=null） */
    @GetMapping("/current")
    public Result<Map<String, Object>> current() {
        return Result.success(listenRoomService.current(UserContext.requireUserId()));
    }

    /** 我的固定房间号（开过一次房间后一直不变，房间没开时也能拿到） */
    @GetMapping("/mine")
    public Result<Map<String, Object>> mine() {
        return Result.success(listenRoomService.mine(UserContext.requireUserId()));
    }

    /** 房间列表（发现房间）：进行中的房间，可直接加入 */
    @GetMapping("/rooms")
    public Result<List<Map<String, Object>>> rooms(@RequestParam(required = false) Integer limit) {
        return Result.success(listenRoomService.listOpenRooms(UserContext.requireUserId(), limit));
    }

    /** 房主踢人 */
    @DeleteMapping("/{roomNo}/members/{userId}")
    public Result<Void> kick(@PathVariable String roomNo, @PathVariable Long userId) {
        listenRoomService.kick(UserContext.requireUserId(), roomNo, userId);
        return Result.success("已移出房间", null);
    }

    /** 房主转让 */
    @PostMapping("/{roomNo}/transfer/{userId}")
    public Result<Map<String, Object>> transfer(@PathVariable String roomNo, @PathVariable Long userId) {
        return Result.success("房主已转让", listenRoomService.transfer(
                UserContext.requireUserId(), roomNo, userId));
    }

    /** 房主调整人数上限 */
    @PostMapping("/{roomNo}/config")
    public Result<Map<String, Object>> config(@PathVariable String roomNo, @RequestBody ConfigRequest request) {
        return Result.success("房间设置已更新", listenRoomService.updateConfig(
                UserContext.requireUserId(), roomNo, request.getMemberLimit()));
    }

    /** 创建房间，房主自动在里面 */
    @PostMapping
    public Result<Map<String, Object>> create(@RequestBody(required = false) CreateRequest request) {
        Long songId = request == null ? null : request.getSongId();
        String title = request == null ? null : request.getTitle();
        return Result.success("房间已创建", listenRoomService.create(UserContext.requireUserId(), title, songId));
    }

    /** 按房间号加入 */
    @PostMapping("/{roomNo}/join")
    public Result<Map<String, Object>> join(@PathVariable String roomNo) {
        return Result.success("已加入房间", listenRoomService.join(UserContext.requireUserId(), roomNo));
    }

    /** 房间状态（成员每 2.5 秒轮询；sinceEventId 用于只取新事件） */
    /** 绑定歌单（SRS REC-01）：前端传歌单ID、名称与有序歌曲ID */
    @PostMapping("/{roomNo}/playlist")
    public Result<Map<String, Object>> bindPlaylist(@PathVariable String roomNo, @RequestBody PlaylistRequest request) {
        return Result.success(listenRoomService.bindPlaylist(
                UserContext.requireUserId(), roomNo, request.getPlaylistId(), request.getTitle(), request.getSongIds()));
    }

    /** 歌单下一首 */
    @PostMapping("/{roomNo}/playlist/next")
    public Result<Map<String, Object>> nextPlaylistSong(@PathVariable String roomNo) {
        return Result.success(listenRoomService.nextPlaylistSong(UserContext.requireUserId(), roomNo));
    }

    /** 解除歌单绑定 */
    @DeleteMapping("/{roomNo}/playlist")
    public Result<Map<String, Object>> unbindPlaylist(@PathVariable String roomNo) {
        return Result.success(listenRoomService.unbindPlaylist(UserContext.requireUserId(), roomNo));
    }
    @GetMapping("/{roomNo}/state")
    public Result<Map<String, Object>> state(@PathVariable String roomNo,
                                            @RequestParam(required = false) Long sinceEventId) {
        return Result.success(listenRoomService.state(UserContext.requireUserId(), roomNo, sinceEventId));
    }

    /** 退出房间（房主退出即关闭房间） */
    @DeleteMapping("/{roomNo}/members")
    public Result<Void> leave(@PathVariable String roomNo) {
        listenRoomService.leave(UserContext.requireUserId(), roomNo);
        return Result.success("已退出房间", null);
    }

    /** 房主关闭房间 */
    @PostMapping("/{roomNo}/close")
    public Result<Void> close(@PathVariable String roomNo) {
        listenRoomService.close(UserContext.requireUserId(), roomNo);
        return Result.success("房间已关闭", null);
    }

    /** 房主改房间名（房间号不变） */
    @PostMapping("/{roomNo}/title")
    public Result<Map<String, Object>> rename(@PathVariable String roomNo, @RequestBody TitleRequest request) {
        return Result.success("房间名已更新", listenRoomService.rename(
                UserContext.requireUserId(), roomNo, request.getTitle()));
    }

    /** 房主换歌 */
    @PostMapping("/{roomNo}/song")
    public Result<Map<String, Object>> changeSong(@PathVariable String roomNo, @RequestBody SongRequest request) {
        return Result.success("已换歌", listenRoomService.changeSong(
                UserContext.requireUserId(), roomNo, request.getSongId(), request.getSongTitle()));
    }

    /** 房主同步播放状态（每 5 秒 + 播放/暂停时） */
    @PostMapping("/{roomNo}/sync")
    public Result<Void> sync(@PathVariable String roomNo, @RequestBody SyncRequest request) {
        listenRoomService.sync(UserContext.requireUserId(), roomNo,
                request.getPlaying(), request.getPositionSec(), request.getSongId());
        return Result.success();
    }

    /** 邀请好友一起听（会发一条站内通知） */
    @PostMapping("/{roomNo}/invite/{targetId}")
    public Result<Map<String, Object>> invite(@PathVariable String roomNo, @PathVariable Long targetId) {
        return Result.success("已邀请", listenRoomService.invite(
                UserContext.requireUserId(), roomNo, targetId));
    }

    @Data
    public static class CreateRequest {
        private String title;
        private Long songId;
    }

    @Data
    public static class SongRequest {
        private Long songId;
        private String songTitle;
    }

    @Data
    public static class TitleRequest {
        private String title;
    }

    @Data
    public static class ConfigRequest {
        private Integer memberLimit;
    }

    /** 发弹幕（房间里所有人都能看到） */
    @PostMapping("/{roomNo}/danmaku")
    public Result<Map<String, Object>> danmaku(@PathVariable String roomNo,
                                               @RequestBody DanmakuRequest request) {
        return Result.success("弹幕已发送", listenRoomService.sendDanmaku(
                UserContext.requireUserId(), roomNo, request.getText()));
    }

    @Data
    public static class DanmakuRequest {
        private String text;
    }

    /** 绑定歌单请求体（SRS REC-01） */
    @Data
    public static class PlaylistRequest {
        private Long playlistId;
        private String title;
        private java.util.List<Long> songIds;
    }

    @Data
    public static class SyncRequest {
        private Boolean playing;
        private Integer positionSec;
        private Long songId;
    }
}
