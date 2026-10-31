package com.fantasy.user.pay;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

/**
 * 支付宝 RSA2（SHA256withRSA）签名/验签。
 *
 * <p>刻意不引 alipay-sdk：只需要「按字段排序拼串 + SHA256withRSA」这一件事，
 * JDK 自带的 JCA 足够，少一个第三方依赖也少一份升级风险。</p>
 *
 * <p>待签串规则（官方）：所有参数按 key 字典序，去掉 sign / sign_type 与空值，
 * 拼成 {@code k1=v1&k2=v2}；签名值再对这个字符串做 SHA256withRSA。</p>
 */
@Slf4j
@Component
public class AlipayRsa2 {

    /**
     * 剔除的字段：{@code sign} 永远不参与签名。
     *
     * <p>注意 {@code sign_type} 的处理**请求和回调不一样**：</p>
     * <ul>
     *   <li><b>请求签名</b>：{@code sign_type} 要参与待签串（支付宝网关自己打印的待签串里就带着
     *       {@code sign_type=RSA2}）；之前把它剔掉，导致每个请求都被网关判 40002 验签失败。</li>
     *   <li><b>异步通知验签</b>：按官方示例剔除 {@code sign} 与 {@code sign_type}。</li>
     * </ul>
     */
    private static final String EXCLUDED = "sign";
    private static final String EXCLUDED_TYPE = "sign_type";

    public String sign(Map<String, String> params, String privateKeyBase64) {
        try {
            byte[] der = Base64.getDecoder().decode(strip(privateKeyBase64));
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(key);
            // 请求签名：sign_type 参与
            signature.update(buildContent(params, false).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (Exception e) {
            throw new IllegalStateException("支付宝签名失败：" + e.getMessage(), e);
        }
    }

    public boolean verify(Map<String, String> params, String publicKeyBase64) {
        try {
            byte[] der = Base64.getDecoder().decode(strip(publicKeyBase64));
            PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
            byte[] signatureBytes = Base64.getDecoder().decode(strip(params.get("sign")));
            // 异步通知的待签串在官方文档里说法不一致（有的示例剔除 sign_type、有的不剔除），
            // 两种都试一次：只要是支付宝私钥签出来的，任一形式都能通过，安全性不受影响。
            for (boolean excludeSignType : new boolean[]{true, false}) {
                Signature signature = Signature.getInstance("SHA256withRSA");
                signature.initVerify(key);
                signature.update(buildContent(params, excludeSignType).getBytes(StandardCharsets.UTF_8));
                if (signature.verify(signatureBytes)) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            log.warn("[支付宝] 回调验签异常：{}", e.getMessage());
            return false;
        }
    }

    /** 按字典序拼接待签串；空值不参与 */
    String buildContent(Map<String, String> params) {
        return buildContent(params, true);
    }

    /** @param excludeSignType true 表示 sign_type 不参与（异步通知验签用） */
    String buildContent(Map<String, String> params, boolean excludeSignType) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || value == null || value.isEmpty()) {
                continue;
            }
            if (EXCLUDED.equals(key) || (excludeSignType && EXCLUDED_TYPE.equals(key))) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(key).append('=').append(value);
        }
        return sb.toString();
    }

    private static String strip(String key) {
        if (key == null) {
            throw new IllegalStateException("密钥为空");
        }
        return key.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");
    }
}
