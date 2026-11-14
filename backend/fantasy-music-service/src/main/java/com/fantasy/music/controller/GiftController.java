package com.fantasy.music.controller;

import com.fantasy.common.result.Result;
import com.fantasy.music.entity.Gift;
import com.fantasy.music.service.GiftService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 打赏礼物目录（公开，SRS SET-01） */
@RestController
@RequestMapping("/api/music/gifts")
@RequiredArgsConstructor
public class GiftController {

    private final GiftService giftService;

    @GetMapping
    public Result<List<Gift>> list() {
        return Result.success(giftService.listEnabled());
    }
}
