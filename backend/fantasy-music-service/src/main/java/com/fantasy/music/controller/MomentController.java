package com.fantasy.music.controller;

import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.music.entity.Moment;
import com.fantasy.music.service.MomentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 歌手动态（公开，SRS CRE-05）。
 *
 * <p>歌手主页与动态流都不需要登录即可浏览。</p>
 */
@RestController
@RequestMapping("/api/music/moments")
@RequiredArgsConstructor
public class MomentController {

    private final MomentService momentService;

    /** 全站动态流 */
    @GetMapping
    public Result<PageResult<Moment>> feed(@RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "10") int size) {
        return Result.success(momentService.feed(page, size));
    }

    /** 某个歌手的动态 */
    @GetMapping("/by-singer")
    public Result<PageResult<Moment>> bySinger(@RequestParam Long singerId,
                                               @RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "10") int size) {
        return Result.success(momentService.bySinger(singerId, page, size));
    }
}
