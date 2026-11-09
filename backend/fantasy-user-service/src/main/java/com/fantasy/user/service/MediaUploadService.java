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
 *     <li>音频：发布新歌时上传的本地 MP3 / MP4 文件（{@code uploads/creator/song}）。</li>
 * </ul>
 */
@Slf4j
@Service
public class MediaUploadService {

    /** 单张图片上限，与用户头像保持一致 */
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;

    /** 单个音频/视频文件上限（MP3 / MP4） */
    private static final long MAX_AUDIO_SIZE = 50L * 1024 * 1024;

    /** 允许的图片用途：只用来决定落盘子目录，避免前端随意拼路径 */
    private static final Set<String> ALLOWED_KINDS = Set.of("avatar", "cover");

    /** 允许音频上传的浏览器 Content-Type（部分浏览器会退化成 octet-stream） */
    private static final Set<String> AUDIO_CONTENT_TYPES = Set.of(
            "audio/mpeg", "audio/mp3", "audio/mp4", "audio/x-m4a",
            "video/mp4", "application/mp4", "application/octet-stream", "");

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
        if (!ALLOWED_KINDS.contains(scene)) {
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
        Path targetDir = baseDir.resolve("creator").resolve(scene);
        String filename = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        try {
            Files.createDirectories(targetDir);
            file.transferTo(targetDir.resolve(filename).toFile());
        } catch (IOException e) {
            log.error("[创作者图片上传失败] userId={} kind={}", userId, scene, e);
            throw new BizException("图片保存失败，请稍后再试");
        }
        String url = urlPrefix + "/creator/" + scene + "/" + filename;
        log.info("[创作者图片上传] userId={} kind={} url={}", userId, scene, url);
        return url;
    }

    /**
     * 保存发布新歌时上传的本地音频文件（MP3 / MP4），返回可直接写进歌曲的 audioUrl。
     *
     * @param userId 当前登录用户（仅用于日志排查）
     */
    public String uploadAudio(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要上传的音频文件");
        }
        if (file.getSize() > MAX_AUDIO_SIZE) {
            throw new BizException("音频文件不能超过 50MB");
        }
        String ext = audioExtension(file);
        if (ext == null) {
            throw new BizException("仅支持 MP3 / MP4 文件");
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

    /** MP3 / MP4：扩展名必须是这两种，Content-Type 允许常见值或 octet-stream */
    private String audioExtension(MultipartFile file) {
        String original = file.getOriginalFilename();
        if (!StringUtils.hasText(original) || !original.contains(".")) {
            return null;
        }
        String ext = original.substring(original.lastIndexOf('.') + 1).trim().toLowerCase(Locale.ROOT);
        if (!"mp3".equals(ext) && !"mp4".equals(ext)) {
            return null;
        }
        String contentType = file.getContentType();
        String normalized = contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
        if (!AUDIO_CONTENT_TYPES.contains(normalized)) {
            return null;
        }
        return ext;
    }
}
