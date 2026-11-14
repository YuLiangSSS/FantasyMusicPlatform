package com.fantasy.library.client;

import com.fantasy.common.model.SongVO;
import com.fantasy.common.result.PageResult;
import com.fantasy.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

/**
 * 通过 OpenFeign + Nacos 负载均衡调用曲库服务
 */
@FeignClient(name = "fantasy-music-service", path = "/api/music")
public interface MusicClient {

    @PostMapping("/songs/batch")
    Result<List<SongVO>> songsBatch(@RequestBody Map<String, List<Long>> body);

    @GetMapping("/songs/{id}")
    Result<SongVO> song(@PathVariable("id") Long id);

    @GetMapping("/songs")
    Result<PageResult<SongVO>> songs(@RequestParam("genre") String genre,
                                     @RequestParam("page") int page,
                                     @RequestParam("size") int size);

    @GetMapping("/recommend/hot")
    Result<List<SongVO>> hot(@RequestParam("limit") int limit);

    /** 内部接口：用户是否已购买该收费单曲（下载权益判定） */
    @GetMapping("/internal/purchase/owned")
    Result<java.util.Map<String, Object>> purchaseOwned(@RequestParam("userId") Long userId,
                                                        @RequestParam("songId") Long songId);

    /** 内部接口：冻结歌曲（举报处置联动，SRS ADM-06） */
    @PostMapping("/internal/freeze")
    Result<Map<String, Object>> freezeSong(@RequestParam("songId") Long songId,
                                           @RequestParam("reason") String reason);
}