package com.fantasy.library.controller;

import com.fantasy.common.result.Result;
import com.fantasy.library.entity.Notice;
import com.fantasy.library.service.NoticeService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 平台公告公开接口（首页展示用）。
 *
 * <p>面向所有访客（含未登录），返回当前正在生效的已发布公告；
 * 与消息中心里「按用户的收件箱公告」不同，这里只读公告本体。</p>
 */
@RestController
@RequestMapping("/api/library/notices")
@RequiredArgsConstructor
public class PublicNoticeController {

    private final NoticeService noticeService;

    /** 当前生效中的平台公告（首页展示；未登录也可查看） */
    @GetMapping("/active")
    public Result<List<Notice>> active() {
        return Result.success(noticeService.activeForHome());
    }
}
