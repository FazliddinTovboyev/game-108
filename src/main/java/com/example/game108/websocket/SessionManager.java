package com.example.game108.websocket;

import com.example.game108.dto.GameMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * O'yinchi (playerId) ↔ WebSocket ulanishi. Bitta o'yinchida bitta faol ulanish:
 * yangi oynada ochilsa eskisi yopiladi.
 */
@Slf4j
@Component
public class SessionManager {

    private final ObjectMapper objectMapper;

    // playerId → ulanish (bir vaqtda yozish uchun dekoratorga o'ralgan)
    private final Map<String, WebSocketSession> byPlayer = new ConcurrentHashMap<>();
    // sessionId → playerId
    private final Map<String, String> playerOf = new ConcurrentHashMap<>();

    public SessionManager(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void bind(WebSocketSession raw, String playerId) {
        WebSocketSession session = new ConcurrentWebSocketSessionDecorator(raw, 10_000, 512 * 1024);
        WebSocketSession old = byPlayer.put(playerId, session);
        playerOf.put(raw.getId(), playerId);
        if (old != null && !old.getId().equals(raw.getId())) {
            playerOf.remove(old.getId());
            send(old, toJson(GameMessage.of("REPLACED", null,
                    Map.of("message", "O'yin boshqa oynada ochildi"))));
            try { old.close(CloseStatus.POLICY_VIOLATION); } catch (Exception ignored) {}
        }
        log.debug("Ulanish: {} → {}", raw.getId(), playerId);
    }

    /** Ulanish yopildi. Shu o'yinchining faol ulanishi bo'lsa — playerId, aks holda null. */
    public String unbind(WebSocketSession session) {
        String playerId = playerOf.remove(session.getId());
        if (playerId == null) return null;
        WebSocketSession cur = byPlayer.get(playerId);
        if (cur != null && cur.getId().equals(session.getId())) {
            byPlayer.remove(playerId);
            return playerId;
        }
        return null;
    }

    public String getPlayerId(WebSocketSession session) { return playerOf.get(session.getId()); }

    /** O'yinchi hozir ulanganmi (do'stlar ro'yxatida "onlayn") */
    public boolean isOnline(String playerId) {
        WebSocketSession s = byPlayer.get(playerId);
        return s != null && s.isOpen();
    }

    public void sendToPlayer(String playerId, GameMessage msg) {
        WebSocketSession s = byPlayer.get(playerId);
        if (s != null) send(s, toJson(msg));
    }

    /** Ulanishning o'ziga javob (AUTH dan oldin ham ishlaydi) */
    public void sendDirect(WebSocketSession session, GameMessage msg) {
        String pid = playerOf.get(session.getId());
        WebSocketSession s = pid != null ? byPlayer.getOrDefault(pid, session) : session;
        send(s, toJson(msg));
    }

    private void send(WebSocketSession session, String json) {
        try {
            if (session.isOpen()) session.sendMessage(new TextMessage(json));
        } catch (Exception e) {
            log.warn("Xabar yuborishda xato: {}", e.getMessage());
        }
    }

    private String toJson(Object obj) {
        try { return objectMapper.writeValueAsString(obj); }
        catch (Exception e) { return "{\"type\":\"ERROR\",\"data\":{\"message\":\"JSON xato\"}}"; }
    }
}
