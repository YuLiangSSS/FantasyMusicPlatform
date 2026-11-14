package com.fantasy.user.job;

import com.fantasy.user.service.ListenRoomService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 一起听房间的空闲回收（SRS REC-01「无到期自动关闭」）。
 *
 * <p>每 5 分钟扫一次：房间状态 OPEN 且超过 30 分钟没有任何同步的，直接关闭并清空成员，
 * 避免房间列表里堆一堆早已没人、点进去还显示「进行中」的僵尸房间。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ListenRoomIdleJob {

    private final ListenRoomService listenRoomService;

    /** 是否开启（默认 true；排查问题时可在配置里临时关掉） */
    @Value("${fantasy.listen-room.idle-close-enabled:true}")
    private boolean enabled;

    @Scheduled(fixedDelay = 300_000, initialDelay = 120_000)
    public void closeIdleRooms() {
        if (!enabled) {
            return;
        }
        try {
            int closed = listenRoomService.autoCloseIdleRooms();
            if (closed > 0) {
                log.info("[一起听] 本次自动关闭空闲房间 {} 个", closed);
            }
        } catch (Exception e) {
            log.warn("[一起听] 空闲房间回收失败：{}", e.getMessage());
        }
    }
}
