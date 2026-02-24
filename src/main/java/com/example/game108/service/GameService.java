package com.example.game108.service;

import com.example.game108.dto.GameMessage;
import com.example.game108.model.*;
import com.example.game108.websocket.SessionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class GameService {

    private final Map<String, GameState> games = new ConcurrentHashMap<>();
    private final SessionManager sessionManager;

    // ══════════════════════════════════════════
    //  1. XONA BOSHQARUVI
    // ══════════════════════════════════════════

    public synchronized GameState getOrCreateGame(String gameId) {
        return games.computeIfAbsent(gameId, id -> {
            GameState s = new GameState();
            s.setGameId(id);
            log.info("Yangi xona yaratildi: {}", id);
            return s;
        });
    }

    public GameState getGame(String gameId) {
        GameState s = games.get(gameId);
        if (s == null) throw new IllegalArgumentException("Xona topilmadi: " + gameId);
        return s;
    }

    // ══════════════════════════════════════════
    //  2. O'YINCHI QO'SHISH
    // ══════════════════════════════════════════

    public synchronized void addPlayer(String gameId, String playerId, String username) {
        GameState state = getOrCreateGame(gameId);

        if (state.getPhase() != GameState.Phase.WAITING)
            throw new IllegalStateException("O'yin allaqachon boshlangan!");
        if (state.getPlayers().size() >= 4)
            throw new IllegalStateException("Xona to'liq (max 4 o'yinchi)");

        boolean exists = state.getPlayers().stream().anyMatch(p -> p.getId().equals(playerId));
        if (!exists) {
            state.getPlayers().add(new Player(playerId, username));
            log.info("{} xonaga qo'shildi: {}", username, gameId);
        }

        broadcast(gameId, GameMessage.of("LOBBY_UPDATE", gameId, buildLobbyData(state)));
    }

    // ══════════════════════════════════════════
    //  3. O'YIN BOSHLASH
    // ══════════════════════════════════════════

    public synchronized void startGame(String gameId, String requesterId) {
        GameState state = getGame(gameId);
        if (state.getPhase() != GameState.Phase.WAITING)
            throw new IllegalStateException("O'yin allaqachon boshlangan!");
        if (state.getPlayers().size() < 2)
            throw new IllegalStateException("Kamida 2 o'yinchi kerak!");
        startRound(state);
    }

// GameService.java ichida startRound() metodini TO'LIQ ALMASHTIRING:

    private void startRound(GameState state) {
        state.setRoundNumber(state.getRoundNumber() + 1);
        state.setPhase(GameState.Phase.PLAYING);
        state.getDeck().reset();
        state.getDiscardPile().clear();
        state.clearPenalty();
        state.clearQueenState();
        state.setWinnerId(null);

        List<Player> players = state.getPlayers();
        int dealerIdx = state.getDealerIndex() % players.size();
        state.setDealerIndex(dealerIdx);

        players.forEach(p -> p.getHand().clear());

        // Oddiy o'yinchilarga 4 ta karta
        for (int i = 0; i < players.size(); i++) {
            if (i != dealerIdx)
                players.get(i).addCards(state.getDeck().draw(4));
        }
        // Tarqatuvchiga 3 ta karta
        players.get(dealerIdx).addCards(state.getDeck().draw(3));

        // Ochiq maydon kartasi
        Card fieldCard = state.getDeck().draw();
        state.placeCard(fieldCard);

        // Birinchi yuruvchi → dealerdan keyingisi
        int firstPlayerIdx = (dealerIdx + 1) % players.size();
        state.setCurrentPlayerIndex(firstPlayerIdx);

        // ── Maydon kartasi effekti ──
        applyFieldCardEffect(state, fieldCard);

        log.info("Raund {} boshlandi. Maydon: {}, Birinchi: {}",
                state.getRoundNumber(), fieldCard, state.getCurrentPlayer().getUsername());

        // Har bir o'yinchiga alohida xabar
        for (Player p : players) {
            sendToPlayer(state.getGameId(), p.getId(),
                    GameMessage.of("ROUND_STARTED", state.getGameId(), buildRoundStartData(state, p)));
        }
    }

    private void applyFieldCardEffect(GameState state, Card card) {
        List<Player> players = state.getPlayers();
        int playerCount = players.size();
        if (card.isEight()) {
            log.info("Maydon 8: birinchi o'yinchida navbat qoldi");
            return;
        }
        if (card.isAce()) {
            if (playerCount == 2) {
                // Navbat birinchi o'yinchida qoladi (skip effekti yo'q)
                log.info("Maydon A (2 o'yinchi): birinchi o'yinchida qoldi");
            } else {
                // 3+ o'yinchi: birinchi o'yinchi skip, 3-o'yinchiga o'tadi
                state.nextTurn(); // 2-o'yinchini skip
                log.info("Maydon A ({}  o'yinchi): 3-o'yinchiga o'tdi", playerCount);
            }
            return;
        }
        if (card.isQueen()) {
            state.setQueenActive(true);
            state.setChosenSuit(card.getSuit()); // Damaning o'z masti
            log.info("Maydon Q: {} masti tanlandi", card.getSuit());
            // currentPlayerIndex o'zgarmaydi — birinchi o'yinchi yuradi
            return;
        }
        if (card.isSix()) {
            state.setPenaltyType(PenaltyType.SIX);
            state.setPenaltyCount(1);
            log.info("Maydon 6: ikkinchi o'yinchiga +1 penalty");
            // currentPlayerIndex o'zgarmaydi — birinchi o'yinchi javob berishi mumkin
            return;
        }
        if (card.isSeven()) {
            state.setPenaltyType(PenaltyType.SEVEN);
            state.setPenaltyCount(2);
            log.info("Maydon 7: ikkinchi o'yinchiga +2 penalty");
            return;
        }
        if (card.isSpadesKing()) {
            state.setPenaltyType(PenaltyType.SPADES_KING);
            state.setPenaltyCount(4);
            log.info("Maydon K♠: ikkinchi o'yinchiga +4 penalty");
            return;
        }
    }

    // ══════════════════════════════════════════
    //  4. KARTA YURISH
    // ══════════════════════════════════════════

    public synchronized void playCard(String gameId, String playerId,
                                      Card card, Card.Suit chosenSuit) {
        GameState state = getGame(gameId);
        validateTurn(state, playerId);

        Player player = state.findPlayer(playerId);
        if (player == null || !player.hasCard(card))
            throw new IllegalArgumentException("Sizda bu karta yo'q!");

        validateCardPlay(state, card);

        player.removeCard(card);
        state.placeCard(card);
        state.clearQueenState();

        log.info("{} → {} yurdi", player.getUsername(), card);

        // ── Avval effektni ishlatamiz ──────────────────────────────
        // (qo'l bo'shligidan OLDIN, chunki penalty/skip effektlar kerak)
        if (!player.hasEmptyHand()) {
            // Qo'l bo'sh emas — oddiy effekt
            applyEffect(state, card, chosenSuit);
            broadcastGameState(state, "CARD_PLAYED", Map.of(
                    "playerId", playerId,
                    "card",     card.toDisplay(),
                    "cardSuit", card.getSuit().name(),
                    "cardRank", card.getRank().name()
            ));
            return;
        }

        // ── Qo'l bo'sh — oxirgi karta yurildi ─────────────────────

        // 8 bilan tugash mumkin emas → yerdan olishi shart
        if (card.isEight()) {
            log.info("{} oxirgi kartasi 8 — yerdan olishi kerak", player.getUsername());
            broadcastGameState(state, "CARD_PLAYED", Map.of(
                    "playerId",           playerId,
                    "card",               card.toDisplay(),
                    "cardSuit",           card.getSuit().name(),
                    "cardRank",           card.getRank().name(),
                    "mustDrawAfterEight", true
            ));
            return;
        }

        // Oxirgi karta penalty karta (6, 7, K♠) → effektni ishlatib raundni tugatamiz
        // applyEffect() penalty ni state ga o'rnatadi
        if (card.isSix() || card.isSeven() || card.isSpadesKing()) {
            applyEffect(state, card, chosenSuit);
            // Endi handleRoundEnd() da isPenaltyActive() = true bo'ladi ✅
        }
        // Boshqa kartalar (A, Q, oddiy) uchun alohida effekt yo'q raund oxirida

        handleRoundEnd(state, player);
    }

    // ══════════════════════════════════════════
    //  5. KARTA OLISH
    // ══════════════════════════════════════════

    public synchronized void drawCard(String gameId, String playerId) {
        GameState state = getGame(gameId);
        validateTurn(state, playerId);
        Player player = state.findPlayer(playerId);

        // Penalty holati: majburiy karta olish
        if (state.isPenaltyActive()) {
            int count = state.getPenaltyCount();

            // Penalty uchun yetarli karta bormi?
            int available = state.getDeck().size() + state.getDiscardPile().size() - 1;
            if (available < count) {
                // Kam bo'lsa ham, qancha bo'lsa shu beriladi
                count = Math.max(available, 0);
            }

            boolean reshuffled = state.reshuffleIfNeeded();
            if (reshuffled) {
                log.info("Deka tugadi — reshuffle bo'ldi (penalty olish uchun)");
                broadcastGameState(state, "DECK_RESHUFFLED", Map.of());
            }

            List<Card> penaltyCards = state.getDeck().draw(count);
            player.addCards(penaltyCards);
            state.clearPenalty();
            state.nextTurn();
            log.info("{} penalty {} ta karta oldi", player.getUsername(), count);
            broadcastGameState(state, "PENALTY_TAKEN", Map.of(
                    "playerId", playerId,
                    "count",    count
            ));
            return;
        }

        // Oddiy: 1 ta karta olish — avval reshuffle tekshir
        boolean reshuffled = state.reshuffleIfNeeded();
        if (reshuffled) {
            log.info("Deka tugadi — reshuffle bo'ldi");
            broadcastGameState(state, "DECK_RESHUFFLED", Map.of());
        }

        if (state.getDeck().isEmpty()) {
            // Reshuffle qilgandan keyin ham bo'sh — hech nарsa yo'q
            log.warn("Deka va discard pile bo'm-bo'sh! Karta olish mumkin emas.");
            // Navbatni o'tkazib yuboramiz
            state.nextTurn();
            broadcastGameState(state, "DECK_EMPTY", Map.of(
                    "playerId", playerId
            ));
            return;
        }

        Card drawn = state.getDeck().draw();
        player.addCard(drawn);
        log.info("{} karta oldi: {}", player.getUsername(), drawn);

        // Faqat shu o'yinchiga olingan kartani yuborish
        sendToPlayer(gameId, playerId, GameMessage.of("CARD_DRAWN_YOU", gameId, Map.of(
                "card",     drawn.toDisplay(),
                "cardSuit", drawn.getSuit().name(),
                "cardRank", drawn.getRank().name()
        )));

        // Karta olganidan keyin "Yo'q" tugmasi faollashadi
        broadcastGameState(state, "CARD_DRAWN", Map.of(
                "playerId", playerId,
                "canPass",  true
        ));
    }

    public synchronized void passTurn(String gameId, String playerId) {
        GameState state = getGame(gameId);
        validateTurn(state, playerId);
        log.info("{} navbatni o'tkazdi", playerId);
        state.nextTurn();
        broadcastGameState(state, "TURN_PASSED", Map.of("playerId", playerId));
    }

    // ══════════════════════════════════════════
    //  6. KARTA EFFEKTLARI
    // ══════════════════════════════════════════

    private void applyEffect(GameState state, Card card, Card.Suit chosenSuit) {
        if (card.isSix()) {
            if (state.getPenaltyType() == PenaltyType.SIX)
                state.setPenaltyCount(state.getPenaltyCount() + 1);
            else { state.setPenaltyType(PenaltyType.SIX); state.setPenaltyCount(1); }
            state.nextTurn(); return;
        }
        if (card.isSeven()) {
            if (state.getPenaltyType() == PenaltyType.SEVEN)
                state.setPenaltyCount(state.getPenaltyCount() + 2);
            else { state.setPenaltyType(PenaltyType.SEVEN); state.setPenaltyCount(2); }
            state.nextTurn(); return;
        }
        if (card.isEight()) {
            // Navbat qoladi
            return;
        }
        if (card.isSpadesKing()) {
            state.setPenaltyType(PenaltyType.SPADES_KING);
            state.setPenaltyCount(4);
            state.nextTurn(); return;
        }
        if (card.isAce()) {
            state.skipOneTurn(); return;
        }
        if (card.isQueen()) {
            state.setQueenActive(true);
            state.setChosenSuit(chosenSuit != null ? chosenSuit : card.getSuit());
            state.nextTurn(); return;
        }
        state.nextTurn();
    }

    // ══════════════════════════════════════════
    //  7. VALIDATSIYA
    // ══════════════════════════════════════════

    private void validateTurn(GameState state, String playerId) {
        if (state.getPhase() != GameState.Phase.PLAYING)
            throw new IllegalStateException("O'yin faol emas!");
        if (!state.getCurrentPlayer().getId().equals(playerId))
            throw new IllegalStateException("Siz navbatda emassiz!");
    }

    private void validateCardPlay(GameState state, Card card) {
        PenaltyType pt       = state.getPenaltyType();
        Card.Suit chosenSuit = state.isQueenActive() ? state.getChosenSuit() : null;
        boolean ok = Player.isCardPlayable(card, state.getTopCard(), pt, chosenSuit);
        if (!ok) {
            String hint = pt != PenaltyType.NONE
                    ? "Penalty holatida faqat " + pt + " bilan javob bering yoki karta oling!"
                    : "Bu karta o'ynab bo'lmaydi! Top: " + state.getTopCard();
            throw new IllegalArgumentException(hint);
        }
    }

    // ══════════════════════════════════════════
    //  8. RAUND TUGASHI
    // ══════════════════════════════════════════

    private void handleRoundEnd(GameState state, Player winner) {
        state.setPhase(GameState.Phase.ROUND_END);
        state.setWinnerId(winner.getId());

        List<Player> players = state.getPlayers();
        int winnerIdx        = players.indexOf(winner);
        int nextIdx          = (winnerIdx + 1) % players.size();
        Player nextPlayer    = players.get(nextIdx);

        // ── G'OLIB BALI ──────────────────────────────────────────
        Card lastCard   = state.getTopCard();
        int winnerScore = 0;
        if (lastCard != null && lastCard.isQueen()) {
            winnerScore = lastCard.isSpadesQueen() ? -40 : -20;
        }
        winner.setTotalScore(winner.getTotalScore() + winnerScore);

        // ── PENALTY KARTALAR AVVAL BERILADI ───────────────────────
        // K♠/6/7 bilan raund tugaganda keyingi o'yinchi kartalarni oladi
        // Bu kartalar ballga HAM qo'shiladi (calculatePenaltyPoints ichida)
        if (state.isPenaltyActive()) {
            int count = state.getPenaltyCount();
            state.reshuffleIfNeeded();
            List<Card> penCards = state.getDeck().draw(count);
            nextPlayer.addCards(penCards);
            log.info("{} +{} penalty karta oldi (ballga ham qo'shiladi)",
                    nextPlayer.getUsername(), count);
            state.clearPenalty();
        }

        // ── BOSHQA O'YINCHILAR BALI ───────────────────────────────
        // Penalty kartalar qo'shilganidan KEYIN hisoblanadi
        Map<String, Integer> roundScores = new LinkedHashMap<>();
        roundScores.put(winner.getId(), winnerScore);

        for (Player p : players) {
            if (p.getId().equals(winner.getId())) continue;

            int penalty  = p.calculatePenaltyPoints(); // penalty kartalar ham hisoblangan
            int newTotal = p.getTotalScore() + penalty;

            if (newTotal == 107) {
                log.info("{} 107 ga yetdi → 0 ga qaytdi!", p.getUsername());
                p.setTotalScore(0);
                broadcast(state.getGameId(), GameMessage.of("RESET_107", state.getGameId(),
                        Map.of("playerId", p.getId(), "username", p.getUsername())));
            } else {
                p.setTotalScore(newTotal);
            }
            roundScores.put(p.getId(), penalty);
        }

        log.info("Raund {} tugadi. G'olib: {} ({})",
                state.getRoundNumber(), winner.getUsername(), winnerScore);

        // ── Har bir o'yinchiga ALOHIDA xabar ─────────────────────
        for (Player p : players) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("winnerId",    winner.getId());
            payload.put("winnerName",  winner.getUsername());
            payload.put("winnerScore", winnerScore);
            payload.put("roundScores", roundScores);
            payload.put("totalScores", buildTotalScores(state));
            payload.put("myHand",      buildHandData(p));
            sendToPlayer(state.getGameId(), p.getId(),
                    GameMessage.of("ROUND_END", state.getGameId(), payload));
        }

        // ── O'YIN YAKUNI ──────────────────────────────────────────
        boolean gameOver = state.getPlayers().stream()
                .anyMatch(p -> p.getTotalScore() >= 108);
        if (gameOver) {
            endGame(state);
        }
    }

    private void endGame(GameState state) {
        state.setPhase(GameState.Phase.GAME_END);
        Player gameWinner = state.getPlayers().stream()
                .min(Comparator.comparingInt(Player::getTotalScore)).orElseThrow();
        state.setWinnerId(gameWinner.getId());

        for (Player p : state.getPlayers()) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("winnerId",    gameWinner.getId());
            payload.put("winnerName",  gameWinner.getUsername());
            payload.put("finalScores", buildTotalScores(state));
            payload.put("myHand",      buildHandData(p));  // ← O'z kartasi
            sendToPlayer(state.getGameId(), p.getId(),
                    GameMessage.of("GAME_END", state.getGameId(), payload));
        }
    }

    public synchronized void nextRound(String gameId) {
        GameState state = getGame(gameId);
        if (state.getPhase() != GameState.Phase.ROUND_END) return;

        Player nextDealer = state.getPlayers().stream()
                .max(Comparator.comparingInt(Player::getTotalScore))
                .orElseThrow();

        int nextDealerIdx = state.getPlayers().indexOf(nextDealer);
        state.setDealerIndex(nextDealerIdx);

        log.info("Keyingi tarqatuvchi: {} ({} ball)",
                nextDealer.getUsername(), nextDealer.getTotalScore());

        startRound(state);
    }

    // ══════════════════════════════════════════
    //  9. BROADCAST YORDAMCHILAR
    // ══════════════════════════════════════════

    private void broadcastGameState(GameState state, String eventType, Map<String, Object> extra) {
        for (Player p : state.getPlayers()) {
            Map<String, Object> payload = buildStatePayload(state, p);
            payload.putAll(extra);
            sendToPlayer(state.getGameId(), p.getId(),
                    GameMessage.of(eventType, state.getGameId(), payload));
        }
    }

    private Map<String, Object> buildStatePayload(GameState state, Player forPlayer) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("topCard",         state.getTopCard() != null ? state.getTopCard().toDisplay() : null);
        m.put("topCardSuit",     state.getTopCard() != null ? state.getTopCard().getSuit().name() : null);
        m.put("topCardRank",     state.getTopCard() != null ? state.getTopCard().getRank().name() : null);
        m.put("currentPlayerId", state.getCurrentPlayer().getId());
        m.put("penaltyActive",   state.isPenaltyActive());
        m.put("penaltyCount",    state.getPenaltyCount());
        m.put("penaltyType",     state.getPenaltyType().name());
        m.put("queenActive",     state.isQueenActive());
        m.put("chosenSuit",      state.isQueenActive() && state.getChosenSuit() != null
                ? state.getChosenSuit().name() : null);
        m.put("deckSize",        state.getDeck().size());
        m.put("roundNumber",     state.getRoundNumber());
        m.put("myHand",          buildHandData(forPlayer));
        m.put("players",         buildPlayersData(state, forPlayer.getId()));
        return m;
    }

    private Map<String, Object> buildRoundStartData(GameState state, Player forPlayer) {
        Map<String, Object> m = buildStatePayload(state, forPlayer);
        m.put("dealerId", state.getPlayers().get(state.getDealerIndex()).getId());
        return m;
    }

    private List<Map<String, Object>> buildHandData(Player player) {
        return player.getHand().stream().map(c -> {
            Map<String, Object> cm = new LinkedHashMap<>();
            cm.put("display", c.toDisplay());
            cm.put("suit",    c.getSuit().name());
            cm.put("rank",    c.getRank().name());
            cm.put("points",  c.getPoints());
            return cm;
        }).toList();
    }

    private List<Map<String, Object>> buildPlayersData(GameState state, String myId) {
        return state.getPlayers().stream().map(p -> {
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("id",         p.getId());
            pm.put("username",   p.getUsername());
            pm.put("handSize",   p.handSize());
            pm.put("totalScore", p.getTotalScore());
            pm.put("isMe",       p.getId().equals(myId));
            // Dama holatida barcha o'yinchilarning qo'li ko'rinadi
            if (state.isQueenActive()) {
                pm.put("hand", buildHandData(p));
            }
            return pm;
        }).toList();
    }

    private Map<String, Integer> buildTotalScores(GameState state) {
        Map<String, Integer> scores = new LinkedHashMap<>();
        state.getPlayers().forEach(p -> scores.put(p.getId(), p.getTotalScore()));
        return scores;
    }

    private Map<String, Object> buildLobbyData(GameState state) {
        return Map.of(
                "players", state.getPlayers().stream().map(p ->
                        Map.of("id", p.getId(), "username", p.getUsername())
                ).toList(),
                "phase", state.getPhase().name()
        );
    }

    private void broadcast(String gameId, GameMessage msg) {
        sessionManager.broadcastToGame(gameId, msg);
    }

    private void sendToPlayer(String gameId, String playerId, GameMessage msg) {
        sessionManager.sendToPlayer(gameId, playerId, msg);
    }
}