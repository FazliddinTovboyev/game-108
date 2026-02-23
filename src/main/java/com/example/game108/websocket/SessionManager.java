package com.example.game108.websocket;

import com.example.game108.dto.GameMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
@RequiredArgsConstructor
public class SessionManager {

    private final ObjectMapper objectMapper;

    // gameId → { playerId → session }
    private final Map<String, Map<String, WebSocketSession>> gameSessions = new ConcurrentHashMap<>();

    // sessionId → gameId
    private final Map<String, String> sessionGame   = new ConcurrentHashMap<>();
    // sessionId → playerId
    private final Map<String, String> sessionPlayer = new ConcurrentHashMap<>();

    public void register(String gameId, String playerId, WebSocketSession session) {
        gameSessions.computeIfAbsent(gameId, k -> new ConcurrentHashMap<>())
                    .put(playerId, session);
        sessionGame.put(session.getId(), gameId);
        sessionPlayer.put(session.getId(), playerId);
        log.info("Session ro'yxatdan o'tdi: {} → {}/{}", session.getId(), gameId, playerId);
    }

    public void unregister(WebSocketSession session) {
        String gameId   = sessionGame.remove(session.getId());
        String playerId = sessionPlayer.remove(session.getId());
        if (gameId != null && playerId != null) {
            Map<String, WebSocketSession> room = gameSessions.get(gameId);
            if (room != null) room.remove(playerId);
        }
        log.info("Session o'chirildi: {}", session.getId());
    }

    public String getGameId(WebSocketSession session)   { return sessionGame.get(session.getId()); }
    public String getPlayerId(WebSocketSession session) { return sessionPlayer.get(session.getId()); }

    public void broadcastToGame(String gameId, GameMessage msg) {
        Map<String, WebSocketSession> room = gameSessions.getOrDefault(gameId, Map.of());
        String json = toJson(msg);
        room.values().forEach(s -> send(s, json));
    }

    public void sendToPlayer(String gameId, String playerId, GameMessage msg) {
        Map<String, WebSocketSession> room = gameSessions.get(gameId);
        if (room == null) return;
        WebSocketSession session = room.get(playerId);
        if (session != null) send(session, toJson(msg));
    }

    private void send(WebSocketSession session, String json) {
        try {
            if (session.isOpen()) session.sendMessage(new TextMessage(json));
        } catch (IOException e) {
            log.warn("Xabar yuborishda xato: {}", e.getMessage());
        }
    }

    private String toJson(Object obj) {
        try { return objectMapper.writeValueAsString(obj); }
        catch (Exception e) { return "{\"type\":\"ERROR\",\"data\":{\"message\":\"JSON xato\"}}"; }
    }
}