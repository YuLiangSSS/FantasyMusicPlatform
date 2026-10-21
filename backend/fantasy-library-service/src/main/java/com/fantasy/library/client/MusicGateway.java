package com.fantasy.library.client;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.Result;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 曲库服务调用封装：统一处理 Feign 异常与业务错误码
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MusicGateway {

    private final MusicClient musicClient;

    public List<SongVO> songs(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        try {
            Result<List<SongVO>> result = musicClient.songsBatch(Map.of("ids", ids));
            if (result == null || !result.isOk() || result.getData() == null) {
                throw new BizException("曲库服务返回异常");
            }
            return result.getData();
        } catch (FeignException e) {
            log.error("[Feign] 批量获取歌曲失败 ids={} status={}", ids.size(), e.status());
            throw new BizException("曲库服务暂时不可用，请稍后再试");
        }
    }

    public SongVO song(Long id) {
        try {
            Result<SongVO> result = musicClient.song(id);
            if (result == null || !result.isOk() || result.getData() == null) {
                throw new BizException("歌曲不存在");
            }
            return result.getData();
        } catch (FeignException e) {
            log.error("[Feign] 获取歌曲失败 id={} status={}", id, e.status());
            throw new BizException("曲库服务暂时不可用，请稍后再试");
        }
    }
}
