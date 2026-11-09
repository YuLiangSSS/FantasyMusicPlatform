package com.fantasy.user.pay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fantasy.user.config.PayProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 微信支付 APIv3 的底层协议实现（签名、请求、AES-GCM 解密、平台证书校验）。
 *
 * <p>APIv3 不像支付宝那样「一把私钥签全部」，它要求：</p>
 * <ul>
 *   <li>请求：用<b>商户私钥</b>（apiclient_key.pem，PKCS#8）对
 *       {@code 方法\nURL\n时间戳\n随机串\n请求体\n} 做 RSA-SHA256 签名，放到 Authorization 头；</li>
 *   <li>响应/回调：用微信<b>平台证书</b>校验 {@code 时间戳\n随机串\n响应体\n} 的签名，
 *       证书本身通过 {@code GET /v3/certificates} 拿到，内容用 <b>APIv3 密钥</b>做 AES-256-GCM 解密；</li>
 *   <li>回调里的交易数据在 {@code resource} 字段，同样用 APIv3 密钥 AEAD_AES_256_GCM 解密。</li>
 * </ul>
 *
 * <p>平台证书按序列号缓存在内存里，遇到未知序列号（微信换证）时自动重新拉取一次。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WxpayV3 {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String SCHEMA = "WECHATPAY2-SHA256-RSA2048";
    private static final String CERT_PATH = "/v3/certificates";
    /** 平台证书缓存（序列号 -> 证书），换证时靠 unknown serial 触发刷新 */
    private final Map<String, X509Certificate> platformCerts = new LinkedHashMap<>();
    private volatile long certFetchedAt = 0L;
    private final PayProperties payProperties;

    /** 通道是否可用：商户号 / AppID / 序列号 / 私钥 / APIv3 密钥都必填 */
    public boolean isEnabled() {
        PayProperties.Wxpay cfg = payProperties.getWxpay();
        return cfg.isEnabled()
                && StringUtils.hasText(cfg.getMchId())
                && StringUtils.hasText(cfg.getAppId())
                && StringUtils.hasText(cfg.getSerialNo())
                && StringUtils.hasText(cfg.getPrivateKey())
                && StringUtils.hasText(cfg.getApiV3Key());
    }

    /** 一步到位的 JSON 请求：自动签名，返回 HTTP 状态 + 响应体 */
    public Response request(String method, String path, String body) {
        String auth = authorization(method, path, body);
        try {
            HttpResponse<String> response = httpClient()
                    .send(requestOf(method, path, body, auth), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Response(response.statusCode(), response.body(), response.headers().firstValue("Wechatpay-Serial").orElse(""));
        } catch (Exception e) {
            throw new IllegalStateException("微信支付请求失败：" + e.getMessage(), e);
        }
    }

    private HttpRequest requestOf(String method, String path, String body, String auth) {
        String base = StringUtils.hasText(payProperties.getWxpay().getGateway())
                ? payProperties.getWxpay().getGateway() : "https://api.mch.weixin.qq.com";
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", auth)
                .header("Accept", "application/json")
                // 微信要求显式 UA 与语言，缺了会返回 406 PARAM_ERROR（踩过）
                .header("Accept-Language", "zh-CN")
                .header("User-Agent", "fantasy-music/1.0 (wechatpay-apiv3)");
        if ("GET".equals(method)) {
            return builder.GET().build();
        }
        // 微信要求带 body 的请求显式声明 Content-Type: application/json，
        // 否则返回 INVALID_REQUEST「Http头Content-Type值必须为application/json」
        builder.header("Content-Type", "application/json");
        return builder.method(method,
                body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
    }

    private HttpClient httpClient() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    /** 生成 Authorization 头：方法\nURL\n时间戳\n随机串\n请求体\n 做 RSA-SHA256 */
    public String authorization(String method, String path, String body) {
        PayProperties.Wxpay cfg = payProperties.getWxpay();
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String message = method + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n" + (body == null ? "" : body) + "\n";
        String signature = sign(message);
        return SCHEMA + " mchid=\"" + cfg.getMchId() + "\",nonce_str=\"" + nonce + "\",signature=\""
                + signature + "\",timestamp=\"" + timestamp + "\",serial_no=\"" + cfg.getSerialNo() + "\"";
    }

    /** 商户私钥签名（PKCS#8，支持 PEM 带/不带头尾） */
    public String sign(String message) {
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(loadPrivateKey(payProperties.getWxpay().getPrivateKey()));
            signature.update(message.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (Exception e) {
            throw new IllegalStateException("微信支付签名失败：" + e.getMessage(), e);
        }
    }

    private static PrivateKey loadPrivateKey(String pemOrBase64) throws Exception {
        String base64 = pemOrBase64
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(base64);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    /** AEAD_AES_256_GCM 解密（回调 resource / 平台证书都用它） */
    public String decryptGcm(String associatedData, String nonce, String ciphertextBase64) {
        try {
            byte[] key = payProperties.getWxpay().getApiV3Key().getBytes(StandardCharsets.UTF_8);
            byte[] data = Base64.getDecoder().decode(ciphertextBase64);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, nonce.getBytes(StandardCharsets.UTF_8)));
            if (StringUtils.hasText(associatedData)) {
                cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            }
            return new String(cipher.doFinal(data), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("微信支付报文解密失败（APIv3 密钥是否正确？）：" + e.getMessage(), e);
        }
    }

    /**
     * 校验回调 / 响应签名。
     *
     * @param serial    应答头 Wechatpay-Serial
     * @param signature 应答头 Wechatpay-Signature
     * @param timestamp 应答头 Wechatpay-Timestamp
     * @param nonce     应答头 Wechatpay-Nonce
     * @param body      原始响应体（必须与收到的一字不差，不能先 parse 再 toString）
     */
    public boolean verifySignature(String serial, String signature, String timestamp, String nonce, String body) {
        if (!StringUtils.hasText(serial) || !StringUtils.hasText(signature)
                || !StringUtils.hasText(timestamp) || !StringUtils.hasText(nonce)) {
            return false;
        }
        X509Certificate cert = platformCert(serial);
        if (cert == null) {
            return false;
        }
        try {
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(cert.getPublicKey());
            verifier.update((timestamp + "\n" + nonce + "\n" + body + "\n").getBytes(StandardCharsets.UTF_8));
            return verifier.verify(Base64.getDecoder().decode(signature));
        } catch (Exception e) {
            log.warn("[微信支付] 验签异常 serial={}：{}", serial, e.getMessage());
            return false;
        }
    }

    /** 取平台证书：内存命中直接返回，否则拉取 /v3/certificates 并解密缓存 */
    public X509Certificate platformCert(String serial) {
        X509Certificate cached = platformCerts.get(serial);
        if (cached != null) {
            return cached;
        }
        if (System.currentTimeMillis() - certFetchedAt > 60_000L) {
            refreshPlatformCerts();
        }
        return platformCerts.get(serial);
    }

    /** 拉取并解密平台证书（APIv3 密钥正确才能解开） */
    public synchronized void refreshPlatformCerts() {
        certFetchedAt = System.currentTimeMillis();
        if (!isEnabled()) {
            return;
        }
        Response response = request("GET", CERT_PATH, null);
        if (response.status != 200) {
            log.warn("[微信支付] 拉取平台证书失败 status={} body={}", response.status, abbreviate(response.body));
            return;
        }
        try {
            JsonNode root = MAPPER.readTree(response.body);
            int loaded = 0;
            for (JsonNode item : root.path("data")) {
                String serial = item.path("serial_no").asText();
                JsonNode enc = item.path("encrypt_certificate");
                String pem = decryptGcm(enc.path("associated_data").asText(),
                        enc.path("nonce").asText(), enc.path("ciphertext").asText());
                X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new java.io.ByteArrayInputStream(pem.getBytes(StandardCharsets.UTF_8)));
                platformCerts.put(serial, cert);
                loaded++;
            }
            log.info("[微信支付] 平台证书已刷新，共 {} 张（序列号 {}）", loaded,
                    String.join(",", new ArrayList<>(platformCerts.keySet())));
        } catch (Exception e) {
            log.warn("[微信支付] 解析平台证书失败：{}", e.getMessage());
        }
    }

    /** 平台证书最近一次刷新时间（供自检接口展示） */
    public long certFetchedAt() {
        return certFetchedAt;
    }

    /** 已缓存的平台证书序列号 */
    public List<String> cachedCertSerials() {
        return new ArrayList<>(platformCerts.keySet());
    }

    public static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 500 ? text : text.substring(0, 500) + "…";
    }

    /** 简易响应包装 */
    public static final class Response {
        public final int status;
        public final String body;
        public final String serial;

        public Response(int status, String body, String serial) {
            this.status = status;
            this.body = body;
            this.serial = serial;
        }
    }
}
