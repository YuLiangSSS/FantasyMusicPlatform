package com.fantasy.user.controller;

import com.fantasy.common.result.Result;
import com.fantasy.common.security.UserContext;
import com.fantasy.user.service.MediaUploadService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * 通用图片上传接口（需要登录）。
 *
 * <p>创作者中心「开通音乐人身份 / 编辑歌手资料」的艺名头像与主页封面都走这里上传本地文件，
 * 返回的 URL 直接写进歌手资料，不再让用户手填图片地址。</p>
 */
@RestController
@RequestMapping("/api/user/uploads")
@RequiredArgsConstructor
public class UploadController {

    private final MediaUploadService mediaUploadService;

    /** 上传图片：kind=avatar（歌手头像）/ cover（主页封面） */
    @PostMapping("/image")
    public Result<Map<String, String>> uploadImage(@RequestParam("file") MultipartFile file,
                                                   @RequestParam(value = "kind", defaultValue = "avatar") String kind) {
        String url = mediaUploadService.uploadImage(UserContext.requireUserId(), file, kind);
        return Result.success("图片上传成功", Map.of("url", url));
    }
}
