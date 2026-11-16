package com.fantasy.music.client;

import com.fantasy.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 调用 library-service 的「不感兴趣」内部接口（SRS PLAY-01：检索排除屏蔽歌曲）。
 * 由 InternalKeyInterceptor 附加 X-Internal-Key。
 */
@FeignClient(name = "fantasy-library-service", contextId = "libraryDislikeClient", path = "/api/library/dislikes")
public interface DislikeClient {

    @GetMapping("/internal/ids")
    Result<List<Long>> internalIds(@RequestParam("userId") Long userId);
}
