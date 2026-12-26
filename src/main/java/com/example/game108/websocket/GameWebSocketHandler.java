package com.example.game108.websocket;

import com.example.game108.auth.AuthService;
import com.example.game108.auth.User;
import com.example.game108.dto.GameMessage;
import com.example.game108.service.GameService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket protokoli. Birinchi xabar — AUTH {token}; o'yinchi ID'si tokendan olinadi
 * (klient yuborgan playerId hisobga olinmaydi).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GameWebSocketHandler extends TextWebSocketHandler {

    private final ObjectMapper   objectMapper;
    private final SessionManager sessionManager;
    private final GameService    gameService;
    private final AuthService    authService;

    /** sessionId → kirgan foydalanuvchi */
    private final Map<String, User> users = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        users.remove(session.getId());
        String playerId = sessionManager.unbind(session);
        if (playerId != null) gameService.onDisconnect(playerId);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        GameMessage msg;
        try {
            msg = objectMapper.readValue(message.getPayload(), GameMessage.class);
        } catch (Exception e) {
            sendError(session, "Xabar formati noto'g'ri");
            return;
        }
        try {
            handle(session, msg);
        } catch (IllegalArgumentException | IllegalStateException e) {
            sendError(session, e.getMessage());
        } catch (Exception e) {
            log.warn("Harakat xatosi ({}): {}", msg.getType(), e.toString(), e);
            sendError(session, "Serverda xatolik");
        }
    }

    private void handle(WebSocketSession session, GameMessage msg) {
        String type = msg.getType() == null ? "" : msg.getType();

        if (type.equals("AUTH")) {
            User user = authService.findByToken(msg.getToken())
                    .orElseThrow(() -> new IllegalStateException("AUTH_FAILED"));
            users.put(session.getId(), user);
            sessionManager.bind(session, user.playerId());
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("id", user.playerId());
            data.put("name", user.displayName());
            data.put("photoUrl", user.photoUrl());
            data.put("guest", user.guest());
            sessionManager.sendDirect(session, GameMessage.of("AUTH_OK", null, data));
            gameService.onConnect(user);
            return;
        }
        if (type.equals("PING")) {
            sessionManager.sendDirect(session, GameMessage.of("PONG", null, Map.of()));
            return;
        }

        User user = users.get(session.getId());
        if (user == null) throw new IllegalStateException("AUTH_REQUIRED");
        String me = user.playerId();

        switch (type) {
            case "QUICK_GAME"   -> gameService.quickGame(user, msg.getMaxPlayers());
            case "CREATE_TABLE" -> gameService.createTable(user, msg.getMaxPlayers(), msg.getSpeed(),
                    Boolean.TRUE.equals(msg.getPrivateTable()), msg.getPassword());
            case "JOIN_TABLE"   -> {
                require(msg.getGameId(), "gameId");
                gameService.joinTable(user, msg.getGameId().trim(), msg.getPassword(), msg.getInvite());
            }
            case "LEAVE_TABLE"  -> gameService.leaveTable(me);
            case "ADD_BOT"      -> gameService.addBot(myTable(me), me);
            case "REMOVE_BOT"   -> gameService.removeBot(myTable(me), me, msg.getTargetId());
            case "START"        -> gameService.startGame(myTable(me), me);
            case "PLAY_CARD"    -> gameService.playCard(myTable(me), me, msg.toCard(), msg.getChosenSuit());
            case "DRAW_CARD"    -> gameService.drawCard(myTable(me), me);
            case "PASS_TURN"    -> gameService.passTurn(myTable(me), me);
            case "READY_NEXT", "NEXT_ROUND" -> gameService.readyNext(myTable(me), me);
            case "NEW_GAME"     -> gameService.newGame(myTable(me), me);
            case "IM_BACK"      -> gameService.imBack(myTable(me), me);
            case "PRACTICE"     -> gameService.practiceGame(user, msg.getMaxPlayers());
            case "HINT"         -> gameService.hint(myTable(me), me);
            case "PAUSE_REQUEST"  -> gameService.requestPause(myTable(me), me);
            case "RESUME_REQUEST" -> gameService.requestResume(myTable(me), me);
            case "VOTE_YES"       -> gameService.vote(myTable(me), me, true);
            case "VOTE_NO"        -> gameService.vote(myTable(me), me, false);
            case "REACT"          -> gameService.react(myTable(me), me, msg.getEmoji());
            default -> sendError(session, "Noma'lum harakat: " + type);
        }
    }

    private String myTable(String playerId) {
        String g = gameService.tableOf(playerId);
        if (g == null) throw new IllegalStateException("Siz hech qaysi stolda emassiz");
        return g;
    }

    private void sendError(WebSocketSession session, String msg) {
        sessionManager.sendDirect(session, GameMessage.error(msg));
    }

    private static void require(String val, String field) {
        if (val == null || val.isBlank())
            throw new IllegalArgumentException(field + " bo'sh bo'lmasligi kerak!");
    }
}
