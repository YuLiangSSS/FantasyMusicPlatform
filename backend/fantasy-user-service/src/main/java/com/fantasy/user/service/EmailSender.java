package com.fantasy.user.service;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.result.ErrorCode;
import com.fantasy.common.util.JsonUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 邮件发送：对接 Spug 推送助手的邮件模板 Webhook。
 *
 * <p>请求格式（POST JSON）：`{"to":"you@example.com","scene":"登录","code":"123456","minute":"5"}`，
 * 模板文案由推送平台配置，例如「您正在进行 ${scene}，本次验证码为：${code}，请在 ${minute} 分钟内输入…」。</p>
 *
 * <p>测试邮箱（`fantasy.mail.test-emails`）与 mock 模式只写日志、不真正发邮件，
 * 便于本地联调与自动化测试；生产环境把 mock 关掉即可。</p>
 */
@Slf4j
@Component
public class EmailSender {

    private final RestClient restClient;

    @Value("${fantasy.mail.url:}")
    private String url;

    /** 模板中的 ${minute}：验证码有效分钟数，默认 5 分钟 */
    @Value("${fantasy.mail.minute-label:5}")
    private String minuteLabel;

    @Value("${fantasy.mail.test-emails:}")
    private String testEmails;

    @Value("${fantasy.mail.mock:false}")
    private boolean mock;

    public EmailSender() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(8000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /** 是否为本地测试邮箱（不真正发邮件） */
    public boolean isTestEmail(String email) {
        if (!StringUtils.hasText(testEmails) || email == null) {
            return false;
        }
        return Arrays.stream(testEmails.split(","))
                .map(String::trim)
                .anyMatch(item -> item.equalsIgnoreCase(email));
    }

    public boolean isMock() {
        return mock;
    }

    /**
     * 发送验证码；失败时抛出业务异常，由调用方决定是否写入 Redis。
     *
     * @param scene 邮件模板中的场景文案，如「登录」「注册」
     */
    public void send(String email, String code, String scene) {
        if (isTestEmail(email) || mock) {
            log.info("[邮箱验证码] 测试/模拟发送 email={} scene={} code={}（{} 分钟内有效）",
                    mask(email), scene, code, minuteLabel);
            return;
        }
        if (!StringUtils.hasText(url)) {
            log.error("[邮箱验证码] 未配置 fantasy.mail.url，无法发送");
            throw BizException.of(ErrorCode.EMAIL_SEND_FAILED);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("to", email);
        body.put("scene", scene);
        body.put("code", code);
        body.put("minute", minuteLabel);

        try {
            String response = restClient.post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            Map<?, ?> json = StringUtils.hasText(response) ? JsonUtils.fromJson(response, Map.class) : null;
            Object status = json == null ? null : json.get("code");
            int codeValue = status instanceof Number number ? number.intValue() : -1;
            if (codeValue != 200) {
                String message = json == null ? "邮件服务无响应" : String.valueOf(json.get("msg"));
                log.warn("[邮箱验证码] 发送失败 email={} code={} msg={}", mask(email), codeValue, message);
                throw new BizException(ErrorCode.EMAIL_SEND_FAILED, "邮件发送失败：" + message);
            }
            log.info("[邮箱验证码] 发送成功 email={} requestId={}", mask(email),
                    json == null ? null : json.get("request_id"));
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("[邮箱验证码] 调用邮件服务异常 email={}", mask(email), e);
            throw BizException.of(ErrorCode.EMAIL_SEND_FAILED);
        }
    }

    public static String mask(String email) {
        if (!StringUtils.hasText(email) || !email.contains("@")) {
            return email;
        }
        int at = email.indexOf('@');
        String name = email.substring(0, at);
        String prefix = name.length() <= 2 ? name.substring(0, 1) + "***" : name.substring(0, 2) + "***";
        return prefix + email.substring(at);
    }
}
