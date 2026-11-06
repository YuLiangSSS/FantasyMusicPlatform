package com.fantasy.library.controller;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.library.entity.SensitiveHit;
import com.fantasy.library.entity.SensitiveWord;
import com.fantasy.library.service.SensitiveWordService;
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

/** 敏感词库管理（SRS BR-08，管理员） */
@RestController
@RequestMapping("/api/library/sensitive")
@RequiredArgsConstructor
public class SensitiveWordController {

    private final SensitiveWordService sensitiveWordService;

    @GetMapping("/words")
    public Result<List<SensitiveWord>> words() {
        requireAdmin();
        return Result.success(sensitiveWordService.listWords());
    }

    @PostMapping("/words")
    public Result<SensitiveWord> addWord(@RequestBody Map<String, String> body) {
        requireAdmin();
        return Result.success("敏感词已添加", sensitiveWordService.addWord(UserContext.requireUserId(),
                body == null ? null : body.get("word")));
    }

    @DeleteMapping("/words/{id}")
    public Result<Void> removeWord(@PathVariable Long id) {
        requireAdmin();
        sensitiveWordService.removeWord(id);
        return Result.success("敏感词已删除", null);
    }

    /** 命中留痕记录 */
    @GetMapping("/hits")
    public Result<PageResult<SensitiveHit>> hits(@RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        requireAdmin();
        return Result.success(sensitiveWordService.listHits(page, size));
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }
}
