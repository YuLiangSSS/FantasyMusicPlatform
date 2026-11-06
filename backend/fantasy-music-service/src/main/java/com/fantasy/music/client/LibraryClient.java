package com.fantasy.music.client;

import com.fantasy.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/** 调用 library-service 的敏感词校验内部接口（SRS BR-08，由 InternalKeyInterceptor 附加内部密钥） */
@FeignClient(name = "fantasy-library-service", contextId = "librarySensitiveClient", path = "/api/library/sensitive/internal")
public interface LibraryClient {

    /** body: { userId?, scene, text } → { pass, hitWord } */
    @PostMapping("/check")
    Result<Map<String, Object>> checkSensitive(@RequestBody Map<String, Object> body);
}