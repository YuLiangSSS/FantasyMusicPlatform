package com.fantasy.library.client;

import com.fantasy.common.exception.BizException;
import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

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

    /**
     * 按流派取候选歌曲（推荐召回使用）
     * <p>推荐属于「尽力而为」的链路：曲库异常时降级为空列表，不影响首页其它模块。</p>
     */
    public List<SongVO> songsByGenre(String genre, int limit) {
        if (!StringUtils.hasText(genre)) {
            return List.of();
        }
        try {
            Result<PageResult<SongVO>> result = musicClient.songs(genre, 1, clamp(limit));
            if (result == null || !result.isOk() || result.getData() == null
                    || result.getData().getRecords() == null) {
                return List.of();
            }
            return result.getData().getRecords();
        } catch (FeignException e) {
            log.warn("[Feign] 按流派取歌失败 genre={} status={}", genre, e.status());
            return List.of();
        }
    }

    /** 全站热门（新用户冷启动使用） */
    public List<SongVO> hotSongs(int limit) {
        try {
            Result<List<SongVO>> result = musicClient.hot(clamp(limit));
            if (result == null || !result.isOk() || result.getData() == null) {
                return List.of();
            }
            return result.getData();
        } catch (FeignException e) {
            log.warn("[Feign] 获取热门歌曲失败 status={}", e.status());
            return List.of();
        }
    }

    /** 是否已购买该收费单曲（下载权益判定；查询失败按未购买处理） */
    public boolean purchased(Long userId, Long songId) {
        if (userId == null || songId == null) {
            return false;
        }
        try {
            Result<Map<String, Object>> result = musicClient.purchaseOwned(userId, songId);
            Map<String, Object> data = result == null ? null : result.getData();
            return data != null && Boolean.TRUE.equals(data.get("owned"));
        } catch (FeignException e) {
            log.warn("[Feign] 查询单曲购买状态失败 userId={} songId={} status={}", userId, songId, e.status());
            return false;
        }
    }

    private int clamp(int limit) {
        return Math.max(1, Math.min(limit, 100));
    }
}
