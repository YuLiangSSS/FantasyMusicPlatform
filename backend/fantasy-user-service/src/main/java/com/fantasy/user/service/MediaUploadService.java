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
 * 通用图片上传（本地对象存储目录，后续可替换为华为云 OBS）。
 *
 * <p>与「用户头像」不同，这里只落地文件并返回访问 URL，不改任何用户资料：
 * 创作者中心开通音乐人身份时上传的歌手头像、歌手主页封面都由它处理，
 * 保存的资料里只留 URL（{@code cre_singer_info.avatar_url} / {@code cover_url}）。</p>
 */
@Slf4j
@Service
public class MediaUploadService {

    /** 单张图片上限，与用户头像保持一致 */
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;

    /** 允许的用途：只用来决定落盘子目录，避免前端随意拼路径 */
    private static final Set<String> ALLOWED_KINDS = Set.of("avatar", "cover");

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
}
