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
 * 通用媒体上传接口（需要登录）。
 *
 * <p>创作者中心里的本地文件都走这里上传，返回的 URL 直接写进资料 / 歌曲，不再让用户手填地址：
 * 歌手头像与主页封面、发布新歌时的歌曲封面（图片），以及新歌音频（MP3 / M4A / AAC / OGG / WAV / FLAC / WEBM 等主流格式）。</p>
 */
@RestController
@RequestMapping("/api/user/uploads")
@RequiredArgsConstructor
public class UploadController {

    private final MediaUploadService mediaUploadService;

    /** 上传图片：kind=avatar（歌手头像）/ cover（主页封面 / 歌曲封面） */
    @PostMapping("/image")
    public Result<Map<String, String>> uploadImage(@RequestParam("file") MultipartFile file,
                                                   @RequestParam(value = "kind", defaultValue = "avatar") String kind) {
        String url = mediaUploadService.uploadImage(UserContext.requireUserId(), file, kind);
        return Result.success("图片上传成功", Map.of("url", url));
    }

    /** 上传歌曲音频：支持 MP3 / M4A / AAC / OGG / WAV / FLAC / WEBM 等主流格式，最大 100MB */
    @PostMapping("/audio")
    public Result<Map<String, String>> uploadAudio(@RequestParam("file") MultipartFile file) {
        String url = mediaUploadService.uploadAudio(UserContext.requireUserId(), file);
        return Result.success("音频上传成功", Map.of("url", url));
    }

    /** 上传视频：kind=moment（动态视频）/ admin-ad（后台广告视频），MP4 / WebM / MOV / M4V / OGV，最大 200MB */
    @PostMapping("/video")
    public Result<Map<String, String>> uploadVideo(@RequestParam("file") MultipartFile file,
                                                   @RequestParam(value = "kind", defaultValue = "moment") String kind) {
        String url = mediaUploadService.uploadVideo(UserContext.requireUserId(), file, kind);
        return Result.success("视频上传成功", Map.of("url", url));
    }
}
