package com.fantasy.user.service;

import com.fantasy.common.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 敏感字段加解密（SRS ACC-05：收款账号 AES 加密入库）。
 *
 * <p>密钥来自 {@code fantasy.crypto.aes-key}（环境变量 {@code FANTASY_CRYPTO_AES_KEY}），
 * 长度不足 16 字节时退化为把配置值补齐；本地开发未配置时使用固定演示密钥并打印告警，
 * 生产必须通过环境变量注入随机密钥。</p>
 *
 * <p>采用 AES-256-GCM（随机 IV + 认证标签），密文格式：<code>base64(iv || ciphertext)</code>。</p>
 */
@Slf4j
@Service
public class CryptoService {

    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec keySpec;

    public CryptoService(@Value("${fantasy.crypto.aes-key:}") String configuredKey) {
        String raw = configuredKey;
        if (!StringUtils.hasText(raw)) {
            // 本地开发兜底：固定演示密钥；生产请注入 FANTASY_CRYPTO_AES_KEY
            raw = "fantasy-demo-aes-key-please-override-in-prod";
            if (!"prod".equalsIgnoreCase(System.getProperty("spring.profiles.active"))) {
                log.warn("[加密] 未配置 fantasy.crypto.aes-key，使用本地演示密钥（生产必须注入 FANTASY_CRYPTO_AES_KEY）");
            }
        }
        byte[] keyBytes;
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            keyBytes = sha.digest(raw.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("初始化加密密钥失败", e);
        }
        this.keySpec = new SecretKeySpec(keyBytes, "AES");
    }

    /** 加密明文，返回 base64(iv||ciphertext) */
    public String encrypt(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(cipherText, 0, out, iv.length, cipherText.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            log.error("[加密失败]", e);
            throw new BizException("加密处理失败");
        }
    }

    /** 解密 base64(iv||ciphertext)；空值返回空串，非法密文返回空串（避免脏数据阻断列表） */
    public String decrypt(String encoded) {
        if (!StringUtils.hasText(encoded)) {
            return "";
        }
        try {
            byte[] data = Base64.getDecoder().decode(encoded);
            if (data.length < GCM_IV_LENGTH) {
                return "";
            }
            byte[] iv = new byte[GCM_IV_LENGTH];
            System.arraycopy(data, 0, iv, 0, GCM_IV_LENGTH);
            byte[] cipherText = new byte[data.length - GCM_IV_LENGTH];
            System.arraycopy(data, GCM_IV_LENGTH, cipherText, 0, cipherText.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(GCM_TAG_BITS, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("[解密失败，返回空]", e.getMessage());
            return "";
        }
    }

    /** SHA-256 摘要（十六进制），用于密文去重比对 */
    public String sha256(String value) {
        if (value == null) {
            return null;
        }
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("计算摘要失败", e);
        }
    }
}
