package com.fantasy.user.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 一起听房间的 WebSocket 推送（SRS REC-01）。
 *
 * <p>房间状态变化（换歌、暂停、成员进出、弹幕、关房）时由 {@link ListenRoomService} 调用
 * {@link #broadcast(String, Map)}，把最新状态推给房间内所有在线连接；客户端连不上时仍可退回 2.5s 轮询。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ListenRoomWsHandler extends TextWebSocketHandler {

    /** roomNo -> 连接集合 */
    private static final Map<String, Set<WebSocketSession>> ROOMS = new ConcurrentHashMap<>();

    private final ObjectMapper objectMapper;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String roomNo = roomNoOf(session);
        if (roomNo == null) {
            closeQuietly(session);
            return;
        }
        ROOMS.computeIfAbsent(roomNo, k -> ConcurrentHashMap.newKeySet()).add(session);
        log.debug("[一起听WS] 连接建立 roomNo={} 当前 {} 人", roomNo, ROOMS.get(roomNo).size());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, org.springframework.web.socket.CloseStatus status) {
        String roomNo = roomNoOf(session);
        if (roomNo != null) {
            Set<WebSocketSession> sessions = ROOMS.get(roomNo);
            if (sessions != null) {
                sessions.remove(session);
                if (sessions.isEmpty()) {
                    ROOMS.remove(roomNo);
                }
            }
        }
        log.debug("[一起听WS] 连接关闭 roomNo={} status={}", roomNo, status);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        // 客户端只发心跳，服务端回 pong，避免中间代理断开空闲连接
        if (message.getPayload() != null && message.getPayload().contains("ping")) {
            session.sendMessage(new TextMessage("{\"type\":\"pong\"}"));
        }
    }

    /** 向房间内所有连接广播一条 JSON */
    public void broadcast(String roomNo, Map<String, Object> payload) {
        Set<WebSocketSession> sessions = ROOMS.get(roomNo);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            log.warn("[一起听WS] 序列化失败 roomNo={}：{}", roomNo, e.getMessage());
            return;
        }
        TextMessage message = new TextMessage(json);
        for (WebSocketSession session : sessions) {
            try {
                if (session.isOpen()) {
                    session.sendMessage(message);
                }
            } catch (Exception e) {
                log.debug("[一起听WS] 推送失败 roomNo={}：{}", roomNo, e.getMessage());
            }
        }
    }

    /** 房间在线连接数（前端展示用） */
    public int onlineCount(String roomNo) {
        Set<WebSocketSession> sessions = ROOMS.get(roomNo);
        return sessions == null ? 0 : sessions.size();
    }

    private String roomNoOf(WebSocketSession session) {
        Object value = session.getAttributes().get("roomNo");
        return value == null ? null : value.toString();
    }

    private void closeQuietly(WebSocketSession session) {
        try {
            session.close();
        } catch (Exception ignored) {
        }
    }
}
