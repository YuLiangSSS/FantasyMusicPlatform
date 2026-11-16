package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.entity.SocialMessage;
import com.fantasy.user.service.SocialService;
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
 * 关注 / 好友 / 私信。
 *
 * <p>互相关注即好友；好友私信无限制，非好友只能「发一条，等对方回复后再发」。</p>
 */
@RestController
@RequestMapping("/api/user/social")
@RequiredArgsConstructor
public class SocialController {

    private final SocialService socialService;

    /** 汇总：关注/粉丝/好友数 + 未读私信 */
    @GetMapping("/summary")
    public Result<Map<String, Object>> summary() {
        return Result.success(socialService.summary(UserContext.requireUserId()));
    }

    /** 我关注的人 */
    @GetMapping("/following")
    public Result<List<Map<String, Object>>> following() {
        return Result.success(socialService.following(UserContext.requireUserId()));
    }

    /** 关注我的人 */
    @GetMapping("/followers")
    public Result<List<Map<String, Object>>> followers() {
        return Result.success(socialService.followers(UserContext.requireUserId()));
    }

    /** 某个用户的关注列表（主页点「关注」数字时用，可以是自己） */
    @GetMapping("/users/{userId}/following")
    public Result<List<Map<String, Object>>> userFollowing(@PathVariable Long userId) {
        return Result.success(socialService.followingOf(UserContext.requireUserId(), userId));
    }

    /** 某个用户的粉丝列表（主页点「粉丝」数字时用，可以是自己） */
    @GetMapping("/users/{userId}/followers")
    public Result<List<Map<String, Object>>> userFollowers(@PathVariable Long userId) {
        return Result.success(socialService.followersOf(UserContext.requireUserId(), userId));
    }

    /** 好友（互关） */
    @GetMapping("/friends")
    public Result<List<Map<String, Object>>> friends() {
        return Result.success(socialService.friends(UserContext.requireUserId()));
    }

    /** 搜人：按用户 ID（8 位数字）精确搜索，或按用户名 / 昵称模糊搜索 */
    @GetMapping("/search")
    public Result<List<Map<String, Object>>> search(@RequestParam(value = "keyword", required = false) String keyword) {
        return Result.success(socialService.search(UserContext.requireUserId(), keyword));
    }

    /** 与某人的关系（是否关注/好友/能否发私信） */
    @GetMapping("/relation/{targetId}")
    public Result<Map<String, Object>> relation(@PathVariable Long targetId) {
        return Result.success(socialService.relation(UserContext.requireUserId(), targetId));
    }

    /** 他人主页信息：关注数 / 粉丝数 / 好友数 + 与我的关系（评论区点昵称查看主页） */
    @GetMapping("/stats/{targetId}")
    public Result<Map<String, Object>> profileStats(@PathVariable Long targetId) {
        return Result.success(socialService.profileStats(UserContext.requireUserId(), targetId));
    }

    @PostMapping("/follow/{targetId}")
    public Result<Map<String, Object>> follow(@PathVariable Long targetId) {
        return Result.success("已关注", socialService.follow(UserContext.requireUserId(), targetId));
    }

    @DeleteMapping("/follow/{targetId}")
    public Result<Map<String, Object>> unfollow(@PathVariable Long targetId) {
        return Result.success("已取消关注", socialService.unfollow(UserContext.requireUserId(), targetId));
    }

    /** 会话列表（SVC-08 会话表：含未读数 / 置顶 / 免打扰） */
    @GetMapping("/conversations")
    public Result<List<Map<String, Object>>> conversations() {
        return Result.success(socialService.sessions(UserContext.requireUserId()));
    }

    /** 会话置顶（pinned=true/false） */
    @PostMapping("/sessions/{peerId}/pin")
    public Result<Map<String, Object>> pin(@PathVariable Long peerId,
                                           @RequestParam(defaultValue = "true") boolean pinned) {
        return Result.success(socialService.pinSession(UserContext.requireUserId(), peerId, pinned));
    }

    /** 会话免打扰（muted=true/false） */
    @PostMapping("/sessions/{peerId}/mute")
    public Result<Map<String, Object>> mute(@PathVariable Long peerId,
                                            @RequestParam(defaultValue = "true") boolean muted) {
        return Result.success(socialService.muteSession(UserContext.requireUserId(), peerId, muted));
    }

    /** 与某人的消息（读取即已读） */
    @GetMapping("/messages/{peerId}")
    public Result<List<SocialMessage>> messages(@PathVariable Long peerId) {
        return Result.success(socialService.conversation(UserContext.requireUserId(), peerId));
    }

    /** 发私信 */
    @PostMapping("/messages")
    public Result<Map<String, Object>> send(@RequestBody SendRequest request) {
        return Result.success("已发送", socialService.send(
                UserContext.requireUserId(), request.getToId(), request.getContent(), request.getType()));
    }

    /** 标记与某人的会话已读（SRS SOC-03 独立已读接口） */
    @PostMapping("/messages/{peerId}/read")
    public Result<Map<String, Object>> markRead(@PathVariable Long peerId) {
        return Result.success(socialService.markRead(UserContext.requireUserId(), peerId));
    }
    /** 未读数 */
    @GetMapping("/unread")
    public Result<Integer> unread() {
        return Result.success(socialService.unread(UserContext.requireUserId()));
    }

    @Data
    public static class SendRequest {
        private Long toId;
        private String content;
        /** TEXT / IMAGE（图片消息 content 传图片 URL） */
        private String type;
    }
}
