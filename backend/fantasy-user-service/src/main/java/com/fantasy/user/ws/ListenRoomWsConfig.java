package com.fantasy.user.ws;

import com.fantasy.user.service.ListenRoomService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;

/**
 * 一起听 WebSocket 入口（SRS REC-01）：/ws/listen-room?roomNo=xxx&token=xxx
 *
 * <p>握手阶段校验房间是否存在、token 是否有效，把 roomNo 塞进会话属性，
 * 之后由 {@link ListenRoomWsHandler} 按房间广播状态。</p>
 */
@Slf4j
@Component
@EnableWebSocket
@RequiredArgsConstructor
public class ListenRoomWsConfig implements WebSocketConfigurer {

    private final ListenRoomWsHandler handler;
    private final ListenRoomService listenRoomService;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws/listen-room")
                .addInterceptors(new RoomHandshakeInterceptor())
                .setAllowedOriginPatterns("*");
    }

    private class RoomHandshakeInterceptor implements HandshakeInterceptor {

        @Override
        public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                       WebSocketHandler wsHandler, Map<String, Object> attributes) {
            URI uri = request.getURI();
            var params = UriComponentsBuilder.fromUri(uri).build().getQueryParams();
            String roomNo = params.getFirst("roomNo");
            if (roomNo == null || roomNo.isBlank()) {
                log.debug("[一起听WS] 握手缺少 roomNo");
                return false;
            }
            try {
                listenRoomService.requireRoomForWs(roomNo);
            } catch (Exception e) {
                log.debug("[一起听WS] 房间不存在 roomNo={}", roomNo);
                return false;
            }
            attributes.put("roomNo", roomNo);
            return true;
        }

        @Override
        public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Exception exception) {
        }
    }
}
