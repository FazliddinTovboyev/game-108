package com.example.game108.websocket;

import com.example.game108.dto.GameMessage;
import com.example.game108.service.GameService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Slf4j
@Component
@RequiredArgsConstructor
public class GameWebSocketHandler extends TextWebSocketHandler {

    private final ObjectMapper   objectMapper;
    private final SessionManager sessionManager;
    private final GameService    gameService;

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessionManager.unregister(session);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            GameMessage msg = objectMapper.readValue(message.getPayload(), GameMessage.class);
            handle(session, msg);
        } catch (Exception e) {
            sendError(session, e.getMessage());
        }
    }

    private void handle(WebSocketSession session, GameMessage msg) {
        try {
            switch (msg.getType()) {

                case "JOIN" -> {
                    validate(msg.getGameId(), "gameId");
                    validate(msg.getPlayerId(), "playerId");
                    String username = msg.getPlayerId(); // soddalik uchun id = username
                    sessionManager.register(msg.getGameId(), msg.getPlayerId(), session);
                    gameService.addPlayer(msg.getGameId(), msg.getPlayerId(), username);
                }

                case "START" -> {
                    String gameId   = sessionManager.getGameId(session);
                    String playerId = sessionManager.getPlayerId(session);
                    gameService.startGame(gameId, playerId);
                }

                case "PLAY_CARD" -> {
                    String gameId   = sessionManager.getGameId(session);
                    String playerId = sessionManager.getPlayerId(session);
                    gameService.playCard(gameId, playerId, msg.toCard(), msg.getChosenSuit());
                }

                case "PASS_TURN" -> {
                    String gameId   = sessionManager.getGameId(session);
                    String playerId = sessionManager.getPlayerId(session);
                    gameService.passTurn(gameId, playerId);
                }

                case "DRAW_CARD" -> {
                    String gameId   = sessionManager.getGameId(session);
                    String playerId = sessionManager.getPlayerId(session);
                    gameService.drawCard(gameId, playerId);
                }

                case "NEXT_ROUND" -> {
                    String gameId = sessionManager.getGameId(session);
                    gameService.nextRound(gameId);
                }

                default -> sendError(session, "Noma'lum harakat: " + msg.getType());
            }
        } catch (Exception e) {
            log.warn("Harakat xatosi: {}", e.getMessage());
            sendError(session, e.getMessage());
        }
    }

    private void sendError(WebSocketSession session, String msg) {
        try {
            String json = objectMapper.writeValueAsString(GameMessage.error(msg));
            if (session.isOpen()) session.sendMessage(new TextMessage(json));
        } catch (Exception ignored) {}
    }

    private void validate(String val, String field) {
        if (val == null || val.isBlank())
            throw new IllegalArgumentException(field + " bo'sh bo'lmasligi kerak!");
    }
}