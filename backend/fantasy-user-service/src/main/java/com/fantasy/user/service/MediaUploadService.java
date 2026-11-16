package com.fantasy.user.service;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 通用媒体上传（本地对象存储目录，后续可替换为华为云 OBS）。
 *
 * <p>与「用户头像」不同，这里只落地文件并返回访问 URL，不改任何用户资料：</p>
 * <ul>
 *     <li>图片：创作者中心开通音乐人身份时的歌手头像、歌手主页封面；
 *         发布新歌时的歌曲封面（{@code uploads/creator/cover}）；</li>
 *     <li>音频：发布新歌时上传的本地音频文件（MP3 / M4A / AAC / OGG / WAV / FLAC / WEBM 等，{@code uploads/creator/song}）。</li>
 * </ul>
 */
@Slf4j
@Service
public class MediaUploadService {

    /** 单张图片上限，与用户头像保持一致 */
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;

    /** 单个音频/视频文件上限（无损格式如 WAV / FLAC 体积较大，留足空间） */
    private static final long MAX_AUDIO_SIZE = 100L * 1024 * 1024;

    /** 动态视频上限 200MB（手机拍摄的短视频常见 50~150MB） */
    private static final long MAX_VIDEO_SIZE = 200L * 1024 * 1024;

    /**
     * 允许的图片用途：kind → 落盘子目录。
     * creator/* 给创作者中心用，admin/* 给后台运营用；新增图片字段时在这里登记，
     * 前端只允许从本机选文件上传，不再手填图片地址。
     */
    private static final java.util.Map<String, String> IMAGE_KIND_DIRS = java.util.Map.of(
            "avatar", "creator/avatar",
            "cover", "creator/cover",
            "chat", "creator/chat",
            "moment", "creator/moment",
            "report", "creator/report",
            "playlist", "library/playlist-cover",
            "admin-avatar", "admin/avatar",
            "admin-cover", "admin/cover",
            "admin-ad", "admin/ad");

    /**
     * 允许上传的音频扩展名：覆盖主流格式（含容器格式），
     * 播放端是浏览器/Android WebView，能否出声取决于设备对编码的支持。
     */
    private static final Set<String> AUDIO_EXTENSIONS = Set.of(
            "mp3", "mp4", "m4a", "aac", "ogg", "oga", "opus",
            "wav", "flac", "webm", "aiff", "aif");

    /** audio/* 之外还要额外放行的 Content-Type（视频容器 / 通用二进制） */
    private static final Set<String> AUDIO_EXTRA_CONTENT_TYPES = Set.of(
            "video/mp4", "video/webm", "application/ogg", "application/ogg; codecs=opus",
            "application/octet-stream", "binary/octet-stream", "");

    /** 动态视频允许的扩展名 */
    private static final Set<String> VIDEO_EXTENSIONS = Set.of("mp4", "webm", "mov", "m4v", "ogv");

    @Value("${fantasy.upload.dir:./uploads}")
    private String uploadDir;

    @Value("${fantasy.upload.url-prefix:/uploads}")
    private String urlPrefix;

    /**
     * 保存图片并返回可直接展示的 URL。
     *
     * @param userId 当前登录用户（仅用于日志排查）
     * @param kind   avatar（头像）/ cover（封面）
     */
    public String uploadImage(Long userId, MultipartFile file, String kind) {
        String scene = StringUtils.hasText(kind) ? kind.trim().toLowerCase(Locale.ROOT) : "avatar";
        String dir = IMAGE_KIND_DIRS.get(scene);
        if (dir == null) {
            throw new BizException("不支持的图片用途");
        }
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的图片");
        }
        if (file.getSize() > MAX_IMAGE_SIZE) {
            throw BizException.of(ErrorCode.FILE_TOO_LARGE);
        }
        String ext = allowedExtension(file.getContentType());
        if (ext == null) {
            throw BizException.of(ErrorCode.FILE_TYPE_NOT_ALLOWED);
        }

        Path baseDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path targetDir = baseDir.resolve(dir);
        String filename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Files.createDirectories(targetDir);
            file.transferTo(targetDir.resolve(filename).toFile());
        } catch (IOException e) {
            log.error("[图片上传失败] userId={} kind={}", userId, scene, e);
            throw new BizException("图片保存失败，请稍后再试");
        }
        String url = urlPrefix + "/" + dir + "/" + filename;
        log.info("[图片上传] userId={} kind={} url={}", userId, scene, url);
        return url;
    }

    /**
     * 保存发布新歌时上传的本地音频文件（主流音频格式），返回可直接写进歌曲的 audioUrl。
     *
     * @param userId 当前登录用户（仅用于日志排查）
     */
    public String uploadAudio(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的音频文件");
        }
        if (file.getSize() > MAX_AUDIO_SIZE) {
            throw new BizException("音频文件不能超过 100MB");
        }
        String ext = audioExtension(file);
        if (ext == null) {
            throw new BizException("仅支持常见音频格式（MP3 / M4A / AAC / OGG / WAV / FLAC / WEBM 等）");
        }

        Path baseDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path targetDir = baseDir.resolve("creator").resolve("song");
        String filename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Files.createDirectories(targetDir);
            file.transferTo(targetDir.resolve(filename).toFile());
        } catch (IOException e) {
            log.error("[歌曲音频上传失败] userId={}", userId, e);
            throw new BizException("音频保存失败，请稍后再试");
        }
        String url = urlPrefix + "/creator/song/" + filename;
        log.info("[歌曲音频上传] userId={} size={}KB url={}", userId, file.getSize() / 1024, url);
        return url;
    }

    /**
     * 保存动态视频（SRS CRE-05），返回可直接写进动态的 videoUrl。
     * 支持 MP4 / WebM / MOV / M4V / OGV，单个文件不超过 200MB。
     */
    public String uploadVideo(Long userId, MultipartFile file) {
        return uploadVideo(userId, file, "moment");
    }

    /**
     * 保存视频并返回 URL。kind：moment（动态视频）/ admin-ad（后台广告视频）。
     */
    public String uploadVideo(Long userId, MultipartFile file, String kind) {
        String scene = StringUtils.hasText(kind) ? kind.trim().toLowerCase(Locale.ROOT) : "moment";
        String dir;
        if ("moment".equals(scene)) {
            dir = "creator/moment";
        } else if ("admin-ad".equals(scene)) {
            dir = "admin/ad-video";
        } else {
            throw new BizException("不支持的视频用途");
        }
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的视频文件");
        }
        if (file.getSize() > MAX_VIDEO_SIZE) {
            throw new BizException("视频文件不能超过 200MB");
        }
        String ext = videoExtension(file);
        if (ext == null) {
            throw new BizException("仅支持常见视频格式（MP4 / WebM / MOV / M4V / OGV）");
        }

        Path baseDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path targetDir = baseDir.resolve(dir);
        String filename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Files.createDirectories(targetDir);
            file.transferTo(targetDir.resolve(filename).toFile());
        } catch (IOException e) {
            log.error("[视频上传失败] userId={} kind={}", userId, scene, e);
            throw new BizException("视频保存失败，请稍后再试");
        }
        String url = urlPrefix + "/" + dir + "/" + filename;
        log.info("[视频上传] userId={} kind={} size={}KB url={}", userId, scene, file.getSize() / 1024, url);
        return url;
    }

    private String allowedExtension(String contentType) {
        if (contentType == null) {
            return null;
        }
        return switch (contentType.toLowerCase(Locale.ROOT)) {
            case "image/jpeg", "image/jpg" -> "jpg";
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            case "image/gif" -> "gif";
            default -> null;
        };
    }

    /**
     * 音频校验：扩展名必须在主流音频白名单里；Content-Type 允许 audio/*、
     * 常见视频容器（mp4/webm）或 octet-stream（部分浏览器不提供准确类型）。
     */
    private String audioExtension(MultipartFile file) {
        String original = file.getOriginalFilename();
        if (!StringUtils.hasText(original) || !original.contains(".")) {
            return null;
        }
        String ext = original.substring(original.lastIndexOf('.') + 1).trim().toLowerCase(Locale.ROOT);
        if (!AUDIO_EXTENSIONS.contains(ext)) {
            return null;
        }
        String contentType = file.getContentType();
        String normalized = contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("audio/")) {
            return ext;
        }
        if (!AUDIO_EXTRA_CONTENT_TYPES.contains(normalized)) {
            return null;
        }
        return ext;
    }

    /** 视频校验：扩展名 + Content-Type（部分浏览器给 application/octet-stream） */
    private String videoExtension(MultipartFile file) {
        String original = file.getOriginalFilename();
        if (!StringUtils.hasText(original) || !original.contains(".")) {
            return null;
        }
        String ext = original.substring(original.lastIndexOf('.') + 1).trim().toLowerCase(Locale.ROOT);
        if (!VIDEO_EXTENSIONS.contains(ext)) {
            return null;
        }
        String contentType = file.getContentType();
        String normalized = contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("video/")) {
            return ext;
        }
        if (!Set.of("application/octet-stream", "binary/octet-stream", "").contains(normalized)) {
            return null;
        }
        return ext;
    }
}
