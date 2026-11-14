package com.fantasy.library.service;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.library.client.MusicGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 加密下载（SRS VIP-04）：把音频用 AES-256-GCM 加密后下发，
 * 密钥与 IV 随响应头一起发给已登录且有下载权限的用户，客户端解密后落到本地离线库。
 *
 * <p>这样服务器/网络上落地的始终是密文，离开手机加密存储也无法直接播放。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EncryptedDownloadService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int GCM_TAG_BITS = 128;
    private static final int IV_BYTES = 12;

    private final MusicGateway musicGateway;

    /** 音频文件访问基址（线上由 nginx/网关提供 /audio/**） */
    @Value("${fantasy.media.asset-base-url:http://127.0.0.1:8080}")
    private String assetBaseUrl;

    /** 音频文件本地目录（线上 /opt/fantasy/web；本地 frontend/public），优先读本地 */
    @Value("${fantasy.media.asset-dir:}")
    private String assetDir;

    /** 加密结果：密文字节 + 密钥/IV（base64） */
    public record EncryptedAudio(byte[] data, String key, String iv) {
    }

    /** 读取歌曲音频并加密 */
    public EncryptedAudio encrypt(Long songId) {
        SongVO song = musicGateway.song(songId);
        if (song == null) {
            throw new BizException(404, "歌曲不存在或已下架");
        }
        byte[] raw = fetchAudio(song);
        try {
            byte[] key = new byte[32];
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(key);
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(raw);
            return new EncryptedAudio(encrypted,
                    Base64.getEncoder().encodeToString(key),
                    Base64.getEncoder().encodeToString(iv));
        } catch (Exception e) {
            log.error("[加密下载] 加密失败 songId={}", songId, e);
            throw new BizException(500, "音频加密失败，请稍后再试");
        }
    }

    /** 下载并解密（自测用，也方便排查） */
    public byte[] decrypt(byte[] data, String keyBase64, String ivBase64) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,
                    new SecretKeySpec(Base64.getDecoder().decode(keyBase64), "AES"),
                    new GCMParameterSpec(GCM_TAG_BITS, Base64.getDecoder().decode(ivBase64)));
            return cipher.doFinal(data);
        } catch (Exception e) {
            throw new BizException(400, "解密失败");
        }
    }

    /** 音频地址：绝对地址直接用，相对地址拼资源基址 */
    private byte[] fetchAudio(SongVO song) {
        String audioUrl = song.getAudioUrl();
        if (audioUrl == null || audioUrl.isBlank()) {
            throw new BizException(404, "这首歌没有可下载的音频");
        }
        // 优先读本地文件（更快、也不依赖静态服务器是否响应 Java 客户端）
        byte[] local = readLocal(audioUrl);
        if (local != null) {
            return local;
        }
        String url = audioUrl.startsWith("http") ? audioUrl
                : assetBaseUrl.replaceAll("/$", "") + (audioUrl.startsWith("/") ? audioUrl : "/" + audioUrl);
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() / 100 != 2 || response.body() == null || response.body().length == 0) {
                throw new BizException(502, "音频文件获取失败（" + response.statusCode() + "）");
            }
            return response.body();
        } catch (IOException | InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[加密下载] 拉取音频失败 url={}：{}", url, e.getMessage());
            throw new BizException(502, "音频文件获取失败，请稍后再试");
        }
    }

    /** 从 asset-dir 读本地音频；目录未配置或文件不存在返回 null */
    private byte[] readLocal(String audioUrl) {
        if (assetDir == null || assetDir.isBlank() || audioUrl.startsWith("http")) {
            return null;
        }
        try {
            String relative = audioUrl.startsWith("/") ? audioUrl.substring(1) : audioUrl;
            java.nio.file.Path path = java.nio.file.Paths.get(assetDir).resolve(relative).normalize();
            if (!java.nio.file.Files.isRegularFile(path)) {
                return null;
            }
            // 防止 ../ 越权读取
            if (!path.startsWith(java.nio.file.Paths.get(assetDir).normalize())) {
                return null;
            }
            return java.nio.file.Files.readAllBytes(path);
        } catch (Exception e) {
            log.debug("[加密下载] 本地读取失败 {}：{}", audioUrl, e.getMessage());
            return null;
        }
    }

    /** 供接口返回的响应头 */
    public Map<String, String> headers(EncryptedAudio audio) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("X-Fantasy-Alg", "AES-256-GCM");
        headers.put("X-Fantasy-Key", audio.key());
        headers.put("X-Fantasy-Iv", audio.iv());
        return headers;
    }
}
