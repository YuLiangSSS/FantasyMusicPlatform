package com.fantasy.music.controller;

import com.fantasy.common.constant.CommonConstants;
import com.fantasy.common.result.Result;
import com.fantasy.music.service.CatalogAdminService;
import com.fantasy.music.service.SongPurchaseService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 曲库服务「跨服务内部接口」。
 *
 * <p>仅供 library-service 等内部服务调用（下载权益判定需要知道用户是否已购买收费单曲），
 * 通过 {@code X-Internal-Key} 校验，网关会剥离客户端伪造的同名头。</p>
 */
@RestController
@RequestMapping("/api/music/internal")
@RequiredArgsConstructor
public class MusicInternalController {

    private final SongPurchaseService purchaseService;
    private final CatalogAdminService catalogAdminService;

    @Value("${fantasy.internal.key}")
    private String internalKey;

    /** 用户是否已购买该单曲：{ owned: true/false } */
    @GetMapping("/purchase/owned")
    public Result<Map<String, Object>> owned(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestParam Long userId,
            @RequestParam Long songId) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        return Result.success(Map.of("owned", purchaseService.owned(userId, songId)));
    }

    /** 内部冻结歌曲（举报处置联动，SRS ADM-06）：返回冻结后的歌曲 */
    @PostMapping("/freeze")
    public Result<Map<String, Object>> freeze(
            @RequestHeader(value = CommonConstants.HEADER_INTERNAL_KEY, required = false) String key,
            @RequestParam Long songId,
            @RequestParam(required = false) String reason) {
        if (!StringUtils.hasText(key) || !internalKey.equals(key)) {
            return Result.error(403, "内部接口禁止访问");
        }
        catalogAdminService.freeze(songId, reason);
        return Result.success(Map.of("songId", songId, "frozen", true));
    }
}
