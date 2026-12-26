package com.example.game108.dto;

import com.example.game108.model.Card;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.util.Map;

/**
 * Barcha WebSocket xabarlari shu class orqali.
 * type field orqali action/event farqlanadi.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GameMessage {

    private String type;        // harakat/event nomi
    private String gameId;
    private String playerId;
    private Object data;        // payload

    // ── Karta yurishda ──
    private Card.Suit cardSuit;
    private Card.Rank cardRank;
    private Card.Suit chosenSuit;  // Dama uchun

    // ── Kirish va stollar ──
    private String  token;         // AUTH
    private Integer maxPlayers;    // CREATE_TABLE / QUICK_GAME (2–6)
    private String  speed;         // FAST | NORMAL | SLOW
    private Boolean privateTable;  // CREATE_TABLE
    private String  password;      // CREATE_TABLE / JOIN_TABLE
    private String  invite;        // JOIN_TABLE: havoladagi kalit
    private String  targetId;      // REMOVE_BOT
    private String  emoji;         // REACT: tez reaksiya

    // ── Factory: Server → Client eventlar ──

    public static GameMessage of(String type, String gameId, Object data) {
        GameMessage m = new GameMessage();
        m.type   = type;
        m.gameId = gameId;
        m.data   = data;
        return m;
    }

    public static GameMessage error(String msg) {
        return of("ERROR", null, Map.of("message", msg));
    }

    public Card toCard() {
        if (cardSuit == null || cardRank == null)
            throw new IllegalArgumentException("Karta ma'lumoti to'liq emas");
        return new Card(cardSuit, cardRank);
    }
}