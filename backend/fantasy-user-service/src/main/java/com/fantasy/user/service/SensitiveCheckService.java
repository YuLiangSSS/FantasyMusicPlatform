package com.fantasy.user.service;

import com.fantasy.common.exception.BizException;
import com.fantasy.user.client.LibraryClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 敏感词校验（SRS BR-08）：昵称/简介与私信写入前调用 library-service 的统一词库。
 *
 * <p>校验服务不可用时放行并记日志（可用性优先），命中则抛业务异常。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SensitiveCheckService {

    private final LibraryClient libraryClient;

    public void check(Long userId, String scene, String... texts) {
        for (String text : texts) {
            if (!StringUtils.hasText(text)) {
                continue;
            }
            try {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("userId", userId);
                body.put("scene", scene);
                body.put("text", text);
                var resp = libraryClient.checkSensitive(body);
                Map<String, Object> data = resp == null ? null : resp.getData();
                if (data != null && Boolean.FALSE.equals(data.get("pass"))) {
                    throw new BizException("内容包含敏感词「" + data.get("hitWord") + "」，请修改后再提交");
                }
            } catch (BizException e) {
                throw e;
            } catch (Exception e) {
                log.warn("[敏感词] 校验服务不可用，放行 userId={} scene={}：{}", userId, scene, e.getMessage());
            }
        }
    }
}