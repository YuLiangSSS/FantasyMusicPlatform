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
 * 短信发送：对接 Spug 推送助手的短信模板 Webhook。
 *
 * <p>请求格式（POST JSON）：`{"to":"13800000000","code":"123456","number":"5"}`，
 * 模板文案由推送平台配置，例如「您的验证码是 ${code}，${number} 分钟内有效…」。</p>
 *
 * <p>测试号码（`fantasy.sms.test-phones`）与 mock 模式只写日志、不真正发短信，
 * 便于本地联调与自动化测试；生产环境把 mock 关掉即可。</p>
 */
@Slf4j
@Component
public class SmsSender {

    private final RestClient restClient;

    @Value("${fantasy.sms.url:}")
    private String url;

    /** 模板中的 ${number}：验证码有效分钟数，默认 5 分钟 */
    @Value("${fantasy.sms.number-label:5}")
    private String numberLabel;

    @Value("${fantasy.sms.test-phones:}")
    private String testPhones;

    @Value("${fantasy.sms.mock:false}")
    private boolean mock;

    public SmsSender() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(8000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    /** 是否为本地测试号码（不真正发短信） */
    public boolean isTestPhone(String phone) {
        if (!StringUtils.hasText(testPhones) || phone == null) {
            return false;
        }
        return Arrays.stream(testPhones.split(","))
                .map(String::trim)
                .anyMatch(phone::equals);
    }

    public boolean isMock() {
        return mock;
    }

    /**
     * 发送验证码；失败时抛出业务异常，由调用方决定是否写入 Redis。
     */
    public void send(String phone, String code) {
        if (isTestPhone(phone) || mock) {
            log.info("[短信验证码] 测试/模拟发送 phone={} code={}（{} 分钟内有效）", mask(phone), code, numberLabel);
            return;
        }
        if (!StringUtils.hasText(url)) {
            log.error("[短信验证码] 未配置 fantasy.sms.url，无法发送");
            throw BizException.of(ErrorCode.SMS_SEND_FAILED);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("to", phone);
        body.put("code", code);
        body.put("number", numberLabel);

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
                String message = json == null ? "短信服务无响应" : String.valueOf(json.get("msg"));
                log.warn("[短信验证码] 发送失败 phone={} code={} msg={}", mask(phone), codeValue, message);
                throw new BizException(ErrorCode.SMS_SEND_FAILED, "短信发送失败：" + message);
            }
            log.info("[短信验证码] 发送成功 phone={} requestId={}", mask(phone),
                    json == null ? null : json.get("request_id"));
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("[短信验证码] 调用短信服务异常 phone={}", mask(phone), e);
            throw BizException.of(ErrorCode.SMS_SEND_FAILED);
        }
    }

    public static String mask(String phone) {
        if (!StringUtils.hasText(phone) || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
