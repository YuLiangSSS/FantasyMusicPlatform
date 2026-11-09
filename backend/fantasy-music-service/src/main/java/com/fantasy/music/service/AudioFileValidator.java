package com.fantasy.music.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Locale;

/**
 * 审核前的音频可用性校验：文件必须真实存在、能被读取，并且是浏览器/播放器支持的音频容器。
 *
 * <p>背景：上传目录里的文件可能丢失，或者用户把 QQ 音乐加密的 {@code .mgg} 直接改名成
 * {@code .ogg} 上传。这类音频在浏览器里无法播放，如果只靠「标题 + 歌词」审核就会被
 * AI 判为 SAFE 并自动发布，因此必须在自动/人工审核通过前先做一次真实探测。</p>
 *
 * <p>校验方式：对音频路径发起带 {@code Range} 的 GET，只读取前 4KB，检查 HTTP 状态、
 * Content-Type 与文件头（OggS / fLaC / ID3 / RIFF-WAVE / AIFF / ftyp / EBML / MPEG 帧同步）。
 * {@code /uploads/**} 走网关，{@code /audio/**} 优先读前端 public 目录，读不到再走静态站点。</p>
 */
@Slf4j
@Component
public class AudioFileValidator {

    private static final int HEAD_BYTES = 4096;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Value("${fantasy.media.upload-base-url:http://127.0.0.1:8080}")
    private String uploadBaseUrl;

    @Value("${fantasy.media.asset-base-url:http://127.0.0.1:5173}")
    private String assetBaseUrl;

    @Value("${fantasy.media.asset-dir:frontend/public}")
    private String assetDir;

    @Value("${fantasy.media.timeout-ms:5000}")
    private long timeoutMs;

    /** 探测音频是否可正常播放 */
    public Probe probe(String audioUrl) {
        if (!StringUtils.hasText(audioUrl)) {
            return Probe.fail("没有音频文件");
        }
        String url = audioUrl.trim();
        if (isAbsolute(url)) {
            if (!allowedHost(url)) {
                return Probe.fail("不支持外部音频地址");
            }
            return fetch(url);
        }
        if (!url.startsWith("/")) {
            return Probe.fail("音频地址不合法");
        }
        if (url.startsWith("/uploads/")) {
            return fetch(join(uploadBaseUrl, url));
        }
        if (url.startsWith("/audio/")) {
            Path local = resolveLocalAsset(url);
            if (local != null) {
                return probeFile(local);
            }
            return fetch(join(assetBaseUrl, url));
        }
        return Probe.fail("音频地址不合法");
    }

    private Probe probeFile(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return checkHead(in.readNBytes(HEAD_BYTES));
        } catch (Exception e) {
            log.warn("[音频校验] 本地文件读取失败 path={}：{}", file, e.getMessage());
            return Probe.fail("音频文件不存在或无法读取");
        }
    }

    private Probe fetch(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Range", "bytes=0-4095")
                    .header("Accept", "audio/*,application/ogg,video/mp4,*/*;q=0.5")
                    .GET()
                    .build();
            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            String contentType = response.headers().firstValue("content-type").orElse("")
                    .toLowerCase(Locale.ROOT);
            try (InputStream in = response.body()) {
                if (status != 200 && status != 206) {
                    return Probe.fail("音频文件不存在（HTTP " + status + "）");
                }
                // 静态资源缺失时后端会返回 200 + JSON 错误体，不能当音频通过
                if (contentType.contains("json") || contentType.startsWith("text/")) {
                    return Probe.fail("音频文件不存在或无法访问");
                }
                return checkHead(in.readNBytes(HEAD_BYTES));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Probe.fail("音频校验被中断");
        } catch (Exception e) {
            log.warn("[音频校验] 请求失败 url={}：{}", url, e.getMessage());
            return Probe.fail("音频文件无法访问");
        }
    }

    private Probe checkHead(byte[] head) {
        if (head.length < 12) {
            return Probe.fail("音频文件为空或已损坏");
        }
        if (!looksLikeAudio(head)) {
            return Probe.fail("音频格式不支持或文件已损坏");
        }
        return Probe.ok();
    }

    /** 常见可播放音频容器 / 编码的文件头 */
    private boolean looksLikeAudio(byte[] head) {
        if (ascii(head, 0, "OggS") || ascii(head, 0, "fLaC") || ascii(head, 0, "ID3")) {
            return true;
        }
        if (ascii(head, 0, "RIFF") && ascii(head, 8, "WAVE")) {
            return true;
        }
        if (ascii(head, 0, "FORM") && (ascii(head, 8, "AIFF") || ascii(head, 8, "AIFC"))) {
            return true;
        }
        // WebM / Matroska（EBML）
        if ((head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45
                && (head[2] & 0xFF) == 0xDF && (head[3] & 0xFF) == 0xA3) {
            return true;
        }
        // MP4 / M4A / AAC-in-MP4
        if (ascii(head, 4, "ftyp")) {
            return true;
        }
        // MP3 / ADTS AAC 的帧同步
        return (head[0] & 0xFF) == 0xFF && (head[1] & 0xE0) == 0xE0;
    }

    private boolean ascii(byte[] bytes, int offset, String value) {
        if (bytes.length < offset + value.length()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if ((bytes[offset + i] & 0xFF) != value.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private boolean isAbsolute(String url) {
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    private boolean allowedHost(String url) {
        try {
            String host = URI.create(url).getHost();
            if (!StringUtils.hasText(host)) {
                return false;
            }
            return host.equalsIgnoreCase(hostOf(uploadBaseUrl)) || host.equalsIgnoreCase(hostOf(assetBaseUrl));
        } catch (Exception e) {
            return false;
        }
    }

    private String hostOf(String baseUrl) {
        try {
            return URI.create(baseUrl).getHost();
        } catch (Exception e) {
            return "";
        }
    }

    private String join(String base, String path) {
        return base.replaceAll("/+$", "") + path;
    }

    private Path resolveLocalAsset(String path) {
        try {
            Path root = Paths.get(assetDir).toAbsolutePath().normalize();
            Path file = root.resolve(path.substring(1)).normalize();
            if (!file.startsWith(root) || !Files.isRegularFile(file)) {
                return null;
            }
            return file;
        } catch (Exception e) {
            return null;
        }
    }

    /** 探测结果 */
    public record Probe(boolean playable, String reason) {

        public static Probe ok() {
            return new Probe(true, null);
        }

        public static Probe fail(String reason) {
            return new Probe(false, reason);
        }
    }
}
