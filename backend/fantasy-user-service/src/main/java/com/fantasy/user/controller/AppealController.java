package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.dto.AppealCreateRequest;
import com.fantasy.user.dto.AppealVO;
import com.fantasy.user.dto.BanInfoVO;
import com.fantasy.user.service.AppealService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 用户侧封禁申诉接口
 */
@RestController
@RequestMapping("/api/user/appeals")
@RequiredArgsConstructor
public class AppealController {

    private final AppealService appealService;

    /** 当前账号封禁信息（封禁提示页展示） */
    @GetMapping("/ban-info")
    public Result<BanInfoVO> banInfo() {
        return Result.success(appealService.banInfo(UserContext.requireUserId()));
    }

    /** 上传申诉凭证图片（返回访问URL，提交申诉时回填） */
    @PostMapping("/evidence")
    public Result<Map<String, String>> uploadEvidence(@RequestParam("file") MultipartFile file) {
        String url = appealService.uploadEvidence(UserContext.requireUserId(), file);
        return Result.success("凭证上传成功", Map.of("url", url));
    }

    /** 提交申诉（仅封禁用户可提交） */
    @PostMapping("/submit")
    public Result<AppealVO> submit(@Valid @RequestBody AppealCreateRequest request) {
        return Result.success("申诉已提交，请等待审核", appealService.submitAppeal(UserContext.requireUserId(), request));
    }

    /** 我的申诉记录 */
    @GetMapping("/mine")
    public Result<List<AppealVO>> mine() {
        return Result.success(appealService.myAppeals(UserContext.requireUserId()));
    }
}
