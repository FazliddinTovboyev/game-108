package com.example.game108.service;

import com.example.game108.auth.User;
import com.example.game108.bot.BotStrategy;
import com.example.game108.dto.GameMessage;
import com.example.game108.model.*;
import com.example.game108.websocket.SessionManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * O'yin mantiqi + stollar (xonalar).
 *
 * Qoidalar (karta effektlari, ball, 107 → 0, 108 da tugash) 1–9 bo'limlarda — o'zgarmagan.
 * Stollar, bot, navbat taymeri, qayta ulanish — 10–13 bo'limlarda.
 * Barcha ochiq metodlar synchronized: WebSocket va taymer oqimlari bir-biriga xalaqit bermaydi.
 */
@Slf4j
@Service
public class GameService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String[] BOT_NAMES = {
            "Bot Aziz", "Bot Dilnoza", "Bot Sardor", "Bot Malika", "Bot Jasur", "Bot Nodira", "Bot Bekzod", "Bot Zarina"
    };
    /** Uzilgan o'yinchi qaytishi uchun kutish (ms) */
    static final long DISCONNECTED_GRACE_MS = 5_000;
    /** O'yinchilarsiz qolgan stol shuncha vaqtdan keyin o'chiriladi (ms) */
    static final long EMPTY_TABLE_TTL_MS = 2 * 60_000;
    /** Ketma-ket shuncha marta yurmagan (vaqti tugagan) o'yinchi o'yindan chiqariladi */
    static final int MAX_MISSED_TURNS = 3;

    private final Map<String, GameState> games = new ConcurrentHashMap<>();
    /** playerId → u o'tirgan stol */
    private final Map<String, String> tableOf = new ConcurrentHashMap<>();
    /** stol → odamlar qolmagan vaqt */
    private final Map<String, Long> emptySince = new ConcurrentHashMap<>();

    private final SessionManager sessionManager;
    private final GameScheduler scheduler;
    private final ResultRepository results;
    private final long quickFillMs;
    private final long nextRoundMs;
    private final long botDelayMs;
    private int botCounter = 0;
    private List<GameEndListener> gameEndListeners = List.of();

    /** O'yin tugaganda chaqiriladiganlar: Telegram xabari, statistika va yutuqlar ... */
    @Autowired(required = false)
    public void setGameEndListeners(List<GameEndListener> l) { this.gameEndListeners = l == null ? List.of() : l; }

    @Autowired
    public GameService(SessionManager sessionManager, GameScheduler scheduler, ResultRepository results,
                       @Value("${app.quick-fill-seconds:15}") int quickFillSeconds,
                       @Value("${app.next-round-seconds:12}") int nextRoundSeconds,
                       @Value("${app.bot-delay-ms:1200}") long botDelayMs) {
        this.sessionManager = sessionManager;
        this.scheduler = scheduler;
        this.results = results;
        this.quickFillMs = quickFillSeconds * 1000L;
        this.nextRoundMs = nextRoundSeconds * 1000L;
        this.botDelayMs = botDelayMs;
    }

    // ══════════════════════════════════════════
    //  1. XONA BOSHQARUVI
    // ══════════════════════════════════════════

    public GameState getGame(String gameId) {
        GameState s = gameId == null ? null : games.get(gameId.toUpperCase());
        if (s == null) throw new IllegalArgumentException("Stol topilmadi: " + gameId);
        return s;
    }

    public String tableOf(String playerId) { return tableOf.get(playerId); }

    public GameState getGameOrNull(String gameId) { return gameId == null ? null : games.get(gameId.toUpperCase()); }

    // ══════════════════════════════════════════
    //  3. O'YIN BOSHLASH
    // ══════════════════════════════════════════

    public synchronized void startGame(String gameId, String requesterId) {
        GameState state = getGame(gameId);
        if (state.getPhase() != GameState.Phase.WAITING)
            throw new IllegalStateException("O'yin allaqachon boshlangan!");
        if (!state.isQuick() && !Objects.equals(state.getOwnerId(), requesterId))
            throw new IllegalStateException("O'yinni stol egasi boshlaydi");
        if (state.getPlayers().size() < 2)
            throw new IllegalStateException("Kamida 2 o'yinchi kerak! (\"Bot qo'shish\" mumkin)");
        startRound(state);
    }

    private void startRound(GameState state) {
        state.setRoundNumber(state.getRoundNumber() + 1);
        state.setPhase(GameState.Phase.PLAYING);
        state.getDeck().reset();
        state.getDiscardPile().clear();
        state.clearPenalty();
        state.clearQueenState();
        state.setWinnerId(null);
        state.setNextRoundAt(0);
        state.setQuickStartAt(0);

        List<Player> players = state.getPlayers();
        int dealerIdx = state.getDealerIndex() % players.size();
        if (players.get(dealerIdx).isEliminated())   // chiqqan o'yinchi tarqatuvchi bo'lolmaydi
            dealerIdx = state.nextActiveIndex(dealerIdx);
        state.setDealerIndex(dealerIdx);

        players.forEach(p -> { p.getHand().clear(); p.setReady(false); });

        // Faqat faol (chiqmagan) o'yinchilarga karta; oddiylarga 4 ta
        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            if (p.isEliminated()) continue;          // tomoshabin — karta olmaydi
            if (i != dealerIdx) p.addCards(state.getDeck().draw(4));
        }
        // Tarqatuvchiga 3 ta karta
        players.get(dealerIdx).addCards(state.getDeck().draw(3));

        // Ochiq maydon kartasi
        Card fieldCard = state.getDeck().draw();
        state.placeCard(fieldCard);

        // Birinchi yuruvchi → tarqatuvchidan keyingi faol o'yinchi
        int firstPlayerIdx = state.nextActiveIndex(dealerIdx);
        state.setTurnTo(firstPlayerIdx);

        // ── Maydon kartasi effekti ──
        applyFieldCardEffect(state, fieldCard);

        log.info("[{}] Raund {} boshlandi. Maydon: {}, Birinchi: {}", state.getGameId(),
                state.getRoundNumber(), fieldCard, state.getCurrentPlayer().getUsername());

        armTimers(state);
        // Har bir o'yinchiga alohida xabar
        for (Player p : players) {
            sendToPlayer(p.getId(),
                    GameMessage.of("ROUND_STARTED", state.getGameId(), buildRoundStartData(state, p)));
        }
    }

    private void applyFieldCardEffect(GameState state, Card card) {
        int playerCount = (int) state.activeCount();
        if (card.isEight()) {
            log.debug("Maydon 8: birinchi o'yinchida navbat qoldi");
            return;
        }
        if (card.isAce()) {
            if (playerCount == 2) {
                // Navbat birinchi o'yinchida qoladi (skip effekti yo'q)
                log.debug("Maydon A (2 o'yinchi): birinchi o'yinchida qoldi");
            } else {
                // 3+ o'yinchi: birinchi o'yinchi skip, 3-o'yinchiga o'tadi
                state.nextTurn(); // 2-o'yinchini skip
                log.debug("Maydon A ({}  o'yinchi): 3-o'yinchiga o'tdi", playerCount);
            }
            return;
        }
        if (card.isQueen()) {
            state.setQueenActive(true);
            state.setChosenSuit(card.getSuit()); // Damaning o'z masti
            // currentPlayerIndex o'zgarmaydi — birinchi o'yinchi yuradi
            return;
        }
        if (card.isSix()) {
            state.setPenaltyType(PenaltyType.SIX);
            state.setPenaltyCount(1);
            // currentPlayerIndex o'zgarmaydi — birinchi o'yinchi javob berishi mumkin
            return;
        }
        if (card.isSeven()) {
            state.setPenaltyType(PenaltyType.SEVEN);
            state.setPenaltyCount(2);
            return;
        }
        if (card.isSpadesKing()) {
            state.setPenaltyType(PenaltyType.SPADES_KING);
            state.setPenaltyCount(4);
        }
    }

    // ══════════════════════════════════════════
    //  4. KARTA YURISH
    // ══════════════════════════════════════════

    /** O'yinchining o'zi yurdi */
    public synchronized void playCard(String gameId, String playerId,
                                      Card card, Card.Suit chosenSuit) {
        GameState state = getGame(gameId);
        humanActed(state, playerId);
        doPlayCard(state, playerId, card, chosenSuit);
    }

    private void doPlayCard(GameState state, String playerId, Card card, Card.Suit chosenSuit) {
        validateTurn(state, playerId);
        state.setSkipRun(0);   // karta o'ynaldi — patt hisoblagichi nolga

        Player player = state.findPlayer(playerId);
        if (player == null || !player.hasCard(card))
            throw new IllegalArgumentException("Sizda bu karta yo'q!");

        validateCardPlay(state, card);

        player.removeCard(card);
        state.placeCard(card);
        state.clearQueenState();
        if (card.isSpadesKing()) player.setSpadesKings(player.getSpadesKings() + 1);
        // Karta yurildi — yangi yurish boshlanadi (8 da navbat shu o'yinchida qoladi,
        // u yana 1 marta karta olishi mumkin bo'ladi)
        state.setCurrentPlayerDrew(false);

        log.debug("{} → {} yurdi", player.getUsername(), card);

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
            log.debug("{} oxirgi kartasi 8 — yerdan olishi kerak", player.getUsername());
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
        }
        // Boshqa kartalar (A, Q, oddiy) uchun alohida effekt yo'q raund oxirida

        // Qolgan o'yinchilar g'olibning OXIRGI kartasini ko'rishi uchun — avval
        // yurilgan kartani stolda ko'rsatamiz, so'ng raund oxiri xabari keladi
        broadcastGameState(state, "CARD_PLAYED", Map.of(
                "playerId", player.getId(),
                "card",     card.toDisplay(),
                "cardSuit", card.getSuit().name(),
                "cardRank", card.getRank().name()
        ));

        handleRoundEnd(state, player);
    }

    // ══════════════════════════════════════════
    //  5. KARTA OLISH
    // ══════════════════════════════════════════

    public synchronized void drawCard(String gameId, String playerId) {
        GameState state = getGame(gameId);
        humanActed(state, playerId);
        doDrawCard(state, playerId);
    }

    private void doDrawCard(GameState state, String playerId) {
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
                broadcastGameState(state, "DECK_RESHUFFLED", Map.of());
            }

            List<Card> penaltyCards = state.getDeck().draw(count);
            player.addCards(penaltyCards);
            state.clearPenalty();
            state.nextTurn();
            log.debug("{} penalty {} ta karta oldi", player.getUsername(), count);
            broadcastGameState(state, "PENALTY_TAKEN", Map.of(
                    "playerId", playerId,
                    "count",    count
            ));
            return;
        }

        // Oddiy: navbatda faqat 1 ta karta olinadi
        if (state.isCurrentPlayerDrew())
            throw new IllegalStateException(
                    "Siz bu navbatda karta oldingiz! Karta yuring yoki \"Yo'q\" bosing.");

        // Avval reshuffle tekshir
        boolean reshuffled = state.reshuffleIfNeeded();
        if (reshuffled) {
            broadcastGameState(state, "DECK_RESHUFFLED", Map.of());
        }

        if (state.getDeck().isEmpty()) {
            // Reshuffle qilgandan keyin ham bo'sh — navbatni o'tkazib yuboramiz
            log.warn("Deka va discard pile bo'm-bo'sh! Karta olish mumkin emas.");
            state.nextTurn();
            broadcastGameState(state, "DECK_EMPTY", Map.of(
                    "playerId", playerId
            ));
            return;
        }

        Card drawn = state.getDeck().draw();
        player.addCard(drawn);
        state.setCurrentPlayerDrew(true);
        log.debug("{} karta oldi: {}", player.getUsername(), drawn);

        // Faqat shu o'yinchiga olingan kartani yuborish
        sendToPlayer(playerId, GameMessage.of("CARD_DRAWN_YOU", state.getGameId(), Map.of(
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
        humanActed(state, playerId);
        doPassTurn(state, playerId);
    }

    private void doPassTurn(GameState state, String playerId) {
        validateTurn(state, playerId);
        if (state.isPenaltyActive())
            throw new IllegalStateException(
                    "Jarima bor: javob kartasini yuring yoki " + state.getPenaltyCount() + " ta karta oling!");
        if (!state.isCurrentPlayerDrew())
            throw new IllegalStateException("Avval yerdan karta oling!");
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
        state.setTurnDeadline(0);

        List<Player> players = state.getPlayers();
        int winnerIdx        = players.indexOf(winner);
        int nextIdx          = (winnerIdx + 1) % players.size();
        Player nextPlayer    = players.get(nextIdx);

        // ── G'OLIB BALI ──────────────────────────────────────────
        Card lastCard   = state.getTopCard();
        int winnerScore = 0;
        if (lastCard != null && lastCard.isQueen()) {
            winnerScore = lastCard.isSpadesQueen() ? -40 : -20;
            if (lastCard.isSpadesQueen()) winner.setSpadesQueenFinishes(winner.getSpadesQueenFinishes() + 1);
            else winner.setQueenFinishes(winner.getQueenFinishes() + 1);
        }
        winner.setRoundsWon(winner.getRoundsWon() + 1);
        winner.setTotalScore(winner.getTotalScore() + winnerScore);

        // ── PENALTY KARTALAR AVVAL BERILADI ───────────────────────
        // K♠/6/7 bilan raund tugaganda keyingi o'yinchi kartalarni oladi
        // Bu kartalar ballga HAM qo'shiladi (calculatePenaltyPoints ichida)
        if (state.isPenaltyActive()) {
            int count = state.getPenaltyCount();
            state.reshuffleIfNeeded();
            List<Card> penCards = state.getDeck().draw(count);
            nextPlayer.addCards(penCards);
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
                log.debug("{} 107 ga yetdi → 0 ga qaytdi!", p.getUsername());
                p.setTotalScore(0);
                p.setResets107(p.getResets107() + 1);
                broadcast(state, GameMessage.of("RESET_107", state.getGameId(),
                        Map.of("playerId", p.getId(), "username", p.getUsername())));
            } else {
                p.setTotalScore(newTotal);
            }
            roundScores.put(p.getId(), penalty);
        }

        state.setLastRoundScores(roundScores);
        log.info("[{}] Raund {} tugadi. G'olib: {} ({})", state.getGameId(),
                state.getRoundNumber(), winner.getUsername(), winnerScore);

        // ── 108 GA YETGANLAR CHIQADI (tomoshabin bo'ladi) ─────────
        // Bali 108+ bo'lgan faol o'yinchilar o'yindan chiqadi; qolganlar davom etadi.
        List<Player> aktiv = state.getPlayers().stream().filter(p -> !p.isEliminated()).toList();
        List<Player> yetgan = new ArrayList<>(aktiv.stream()
                .filter(p -> p.getTotalScore() >= 108)
                .sorted(Comparator.comparingInt(Player::getTotalScore).reversed()) // yuqori ball — oldin chiqadi
                .toList());
        List<String> yangiChiqqan = new ArrayList<>();
        if (!yetgan.isEmpty()) {
            // Hamma faol o'yinchi 108 dan oshsa — eng kam ballik omon qoladi (g'olib)
            if (aktiv.size() - yetgan.size() < 1) {
                Player omon = aktiv.stream().min(Comparator.comparingInt(Player::getTotalScore)).orElseThrow();
                yetgan.remove(omon);
            }
            for (Player p : yetgan) {
                p.setEliminated(true);
                state.getEliminationOrder().add(p.getId());
                yangiChiqqan.add(p.getId());
                log.info("[{}] {} 108 ga yetdi ({}) — o'yindan chiqdi", state.getGameId(),
                        p.getUsername(), p.getTotalScore());
            }
        }

        // ── O'YIN YAKUNI: bitta faol o'yinchi qolsa tugaydi ───────
        boolean gameOver = state.activeCount() <= 1;
        if (!gameOver) {
            state.setNextRoundAt(System.currentTimeMillis() + nextRoundMs);
            int round = state.getRoundNumber();
            String gameId = state.getGameId();
            scheduler.schedule(() -> autoNextRound(gameId, round), nextRoundMs);
        }
        state.bumpVersion();

        // Raund tugadi — hammaning qolgan kartalari ochiladi (kim nima bilan qolgani ko'rinsin)
        Map<String, Object> hands = new LinkedHashMap<>();
        for (Player p : players) hands.put(p.getId(), buildHandData(p));

        // ── Har bir o'yinchiga ALOHIDA xabar ─────────────────────
        for (Player p : players) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("winnerId",    winner.getId());
            payload.put("winnerName",  winner.getUsername());
            payload.put("winnerScore", winnerScore);
            payload.put("roundScores", roundScores);
            payload.put("totalScores", buildTotalScores(state));
            payload.put("myHand",      buildHandData(p));
            payload.put("hands",       hands);
            payload.put("players",     buildPlayersData(state, p.getId()));
            payload.put("nextRoundAt", state.getNextRoundAt());
            payload.put("serverTime",  System.currentTimeMillis());
            payload.put("gameOver",    gameOver);
            payload.put("eliminated",  yangiChiqqan);   // shu raundda 108 ga yetib chiqqanlar
            sendToPlayer(p.getId(), GameMessage.of("ROUND_END", state.getGameId(), payload));
        }

        if (gameOver) {
            endGame(state);
        }
    }

    private void endGame(GameState state) {
        state.setPhase(GameState.Phase.GAME_END);
        // G'olib — oxirgi qolgan faol o'yinchi (chiqmagani); bo'lmasa eng kam ballik
        Player gameWinner = state.getPlayers().stream()
                .filter(p -> !p.isEliminated())
                .min(Comparator.comparingInt(Player::getTotalScore))
                .orElseGet(() -> state.getPlayers().stream()
                        .min(Comparator.comparingInt(Player::getTotalScore)).orElseThrow());
        state.setWinnerId(gameWinner.getId());
        assignFinishPlaces(state, gameWinner);

        if (!state.isResultSaved() && !state.isPractice()) {   // mashq o'yini hisobga kirmaydi
            state.setResultSaved(true);
            try { results.save(state); }
            catch (Exception e) { log.warn("Natijani saqlab bo'lmadi: {}", e.getMessage()); }
            for (GameEndListener l : gameEndListeners) {
                try { l.gameEnded(state); }
                catch (Exception e) { log.warn("O'yin tugashi xabari: {}", e.getMessage()); }
            }
        }

        for (Player p : state.getPlayers()) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("winnerId",    gameWinner.getId());
            payload.put("winnerName",  gameWinner.getUsername());
            payload.put("finalScores", buildTotalScores(state));
            payload.put("players",     buildPlayersData(state, p.getId()));
            payload.put("myHand",      buildHandData(p));  // ← O'z kartasi
            payload.put("ownerId",     state.getOwnerId());
            sendToPlayer(p.getId(), GameMessage.of("GAME_END", state.getGameId(), payload));
        }
    }

    /**
     * Yakuniy o'rinlar: g'olib — 1, keyin chiqish tartibiga teskari
     * (eng oxirida chiqqan — 2-o'rin, birinchi chiqqan — eng past o'rin).
     */
    private void assignFinishPlaces(GameState state, Player winner) {
        List<String> order = new ArrayList<>();
        order.add(winner.getId());                       // 1-o'rin
        List<String> elim = state.getEliminationOrder();
        for (int i = elim.size() - 1; i >= 0; i--)       // oxirgi chiqqan yuqoriroq
            if (!order.contains(elim.get(i))) order.add(elim.get(i));
        for (Player p : state.getPlayers())              // ro'yxatda qolgan boshqalar (ehtiyot uchun)
            if (!order.contains(p.getId())) order.add(p.getId());
        for (int i = 0; i < order.size(); i++) {
            Player p = state.findPlayer(order.get(i));
            if (p != null) p.setFinishPlace(i + 1);
        }
    }

    /** O'yinchi "Tayyor" bosdi; hamma (ulangan odamlar) tayyor bo'lsa raund darhol boshlanadi */
    public synchronized void readyNext(String gameId, String playerId) {
        GameState state = getGame(gameId);
        if (state.getPhase() != GameState.Phase.ROUND_END) return;
        Player p = state.findPlayer(playerId);
        if (p == null) return;
        p.setReady(true);
        boolean allReady = state.getPlayers().stream()
                .filter(x -> !x.isBot() && x.isConnected() && !x.isEliminated())
                .allMatch(Player::isReady);
        if (allReady) nextRound(state);
        else broadcast(state, GameMessage.of("READY_UPDATE", gameId, Map.of(
                "players", buildPlayersData(state, null))));
    }

    private synchronized void autoNextRound(String gameId, int round) {
        GameState state = games.get(gameId);
        if (state == null || state.getPhase() != GameState.Phase.ROUND_END || state.getRoundNumber() != round) return;
        if (state.connectedHumanCount() == 0) return; // hech kim yo'q — kutamiz (qayta ulanganda davom etadi)
        nextRound(state);
    }

    private void nextRound(GameState state) {
        Player nextDealer = state.getPlayers().stream()
                .max(Comparator.comparingInt(Player::getTotalScore))
                .orElseThrow();

        int nextDealerIdx = state.getPlayers().indexOf(nextDealer);
        state.setDealerIndex(nextDealerIdx);
        startRound(state);
    }

    // ══════════════════════════════════════════
    //  9. BROADCAST YORDAMCHILAR
    // ══════════════════════════════════════════

    private void broadcastGameState(GameState state, String eventType, Map<String, Object> extra) {
        armTimers(state);
        for (Player p : state.getPlayers()) {
            if (p.isBot()) continue;
            Map<String, Object> payload = buildStatePayload(state, p);
            payload.putAll(extra);
            sendToPlayer(p.getId(), GameMessage.of(eventType, state.getGameId(), payload));
        }
    }

    private Map<String, Object> buildStatePayload(GameState state, Player forPlayer) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("phase",           state.getPhase().name());
        m.put("topCard",         state.getTopCard() != null ? state.getTopCard().toDisplay() : null);
        m.put("topCardSuit",     state.getTopCard() != null ? state.getTopCard().getSuit().name() : null);
        m.put("topCardRank",     state.getTopCard() != null ? state.getTopCard().getRank().name() : null);
        m.put("currentPlayerId", state.getPlayers().isEmpty() ? null : state.getCurrentPlayer().getId());
        m.put("penaltyActive",   state.isPenaltyActive());
        m.put("penaltyCount",    state.getPenaltyCount());
        m.put("penaltyType",     state.getPenaltyType().name());
        m.put("queenActive",     state.isQueenActive());
        m.put("chosenSuit",      state.isQueenActive() && state.getChosenSuit() != null
                ? state.getChosenSuit().name() : null);
        // "Yo'q" tugmasi: joriy o'yinchi shu navbatda karta olgan va jarima yo'q
        m.put("canPass",         state.isCurrentPlayerDrew() && !state.isPenaltyActive());
        m.put("deckSize",        state.getDeck().size());
        m.put("roundNumber",     state.getRoundNumber());
        m.put("turnDeadline",    state.getTurnDeadline());
        m.put("turnSeconds",     state.getSpeed().seconds);
        m.put("serverTime",      System.currentTimeMillis());
        m.put("practice",        state.isPractice());
        m.put("paused",          state.isPaused());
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
            pm.put("photoUrl",   p.getPhotoUrl());
            pm.put("handSize",   p.handSize());
            pm.put("totalScore", p.getTotalScore());
            pm.put("isMe",       p.getId().equals(myId));
            pm.put("isBot",      p.isBot());
            pm.put("connected",  p.isBot() || p.isConnected());
            pm.put("auto",       !p.isBot() && p.isAutoPlayed());
            pm.put("ready",      p.isReady());
            pm.put("eliminated", p.isEliminated());
            pm.put("place",      p.getFinishPlace());
            // Dama holatida barcha o'yinchilarning qo'li ko'rinadi
            if (state.isQueenActive() && state.getPhase() == GameState.Phase.PLAYING) {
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

    /** Stol haqida ma'lumot (kutish xonasi va ro'yxat uchun) */
    private Map<String, Object> buildTableData(GameState state, boolean withInvite) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("gameId",       state.getGameId());
        m.put("ownerId",      state.getOwnerId());
        m.put("maxPlayers",   state.getMaxPlayers());
        m.put("speed",        state.getSpeed().name());
        m.put("turnSeconds",  state.getSpeed().seconds);
        m.put("privateTable", state.isPrivateTable());
        m.put("hasPassword",  state.getPasswordHash() != null);
        m.put("quick",        state.isQuick());
        m.put("practice",     state.isPractice());
        m.put("phase",        state.getPhase().name());
        m.put("quickStartAt", state.getQuickStartAt());
        m.put("serverTime",   System.currentTimeMillis());
        m.put("players",      buildPlayersData(state, null));
        if (withInvite) m.put("inviteKey", state.getInviteKey());
        return m;
    }

    private void broadcastLobby(GameState state) {
        for (Player p : state.getPlayers()) {
            if (p.isBot()) continue;
            sendToPlayer(p.getId(), GameMessage.of("LOBBY_UPDATE", state.getGameId(), buildTableData(state, true)));
        }
    }

    private void broadcast(GameState state, GameMessage msg) {
        for (Player p : state.getPlayers()) if (!p.isBot()) sendToPlayer(p.getId(), msg);
    }

    private void sendToPlayer(String playerId, GameMessage msg) {
        sessionManager.sendToPlayer(playerId, msg);
    }

    // ── Tez reaksiya (emoji) — o'yin holatiga ta'sir qilmaydi ──
    private final java.util.Map<String,Long> reaksiyaVaqt = new java.util.HashMap<>();

    /** Faqat qisqa emoji (1–3 belgi); matn yoki HTML emas. Klient ro'yxatni o'zi tanlaydi. */
    private static boolean emojiOk(String e){
        if (e == null) return false;
        int len = e.length();
        if (len < 1 || len > 12) return false;
        if (e.codePointCount(0, len) > 3) return false;
        for (int i = 0; i < len; i++){ char c = e.charAt(i); if (c=='<'||c=='>'||c=='&'||c<' ') return false; }
        return true;
    }
    /** true — juda tez-tez (spam); aks holda vaqtni yangilaydi. */
    private boolean reaksiyaTezmi(String playerId){
        long now = System.currentTimeMillis();
        Long oxirgi = reaksiyaVaqt.get(playerId);
        if (oxirgi != null && now - oxirgi < 1000) return true;
        reaksiyaVaqt.put(playerId, now);
        return false;
    }

    /** Hammaga qisqa emoji/stiker ko'rsatadi; o'yin qoidalariga tegmaydi. */
    public synchronized void react(String gameId, String playerId, String emoji) {
        GameState s = getGame(gameId);
        if (s.findPlayer(playerId) == null || !emojiOk(emoji)) return;
        if (reaksiyaTezmi(playerId)) return;
        java.util.Map<String,Object> d = new java.util.HashMap<>();
        d.put("playerId", playerId);
        d.put("emoji", emoji);
        broadcast(s, GameMessage.of("REACTION", gameId, d));
    }

    // ══════════════════════════════════════════
    //  9b. PAUZA (hamma rozi bo'lsa to'xtaydi/davom etadi)
    // ══════════════════════════════════════════
    private static final long VOTE_MS = 30_000L;

    public synchronized void requestPause(String gameId, String playerId) {
        GameState s = getGame(gameId);
        if (s.findPlayer(playerId) == null) throw new IllegalStateException("Stolda emassiz");
        if (s.getPhase() != GameState.Phase.PLAYING) throw new IllegalStateException("Hozir pauza qilib bo'lmaydi");
        if (s.isPaused()) throw new IllegalStateException("O'yin allaqachon pauzada");
        if (s.getVoteKind() != null) throw new IllegalStateException("Ovoz berish davom etmoqda");
        if (s.votingHumans().size() <= 1) { doPause(s, playerId); return; }
        startVote(s, "PAUSE", playerId);
    }

    public synchronized void requestResume(String gameId, String playerId) {
        GameState s = getGame(gameId);
        if (s.findPlayer(playerId) == null) throw new IllegalStateException("Stolda emassiz");
        if (!s.isPaused()) throw new IllegalStateException("O'yin pauzada emas");
        if (s.getVoteKind() != null) throw new IllegalStateException("Ovoz berish davom etmoqda");
        if (s.votingHumans().size() <= 1) { doResume(s); return; }
        startVote(s, "RESUME", playerId);
    }

    public synchronized void vote(String gameId, String playerId, boolean yes) {
        GameState s = getGame(gameId);
        if (s.getVoteKind() == null) return;
        Player p = s.findPlayer(playerId);
        if (p == null || p.isBot()) return;
        if (!yes) {                                 // kimdir rad etdi — ovoz bekor
            broadcastVote(s, "VOTE_CANCELLED");
            s.clearVote();
            if (!s.isPaused()) armTimers(s);        // pauza ovozi edi — navbat taymerini tiklaymiz
            return;
        }
        s.getVoteYes().add(playerId);
        if (!maybeFinishVote(s)) broadcastVote(s, "VOTE_UPDATE");
    }

    private void startVote(GameState s, String kind, String by) {
        s.setVoteKind(kind);
        s.setVoteBy(by);
        s.getVoteYes().clear();
        s.getVoteYes().add(by);                     // tashabbuskor roziligi bor
        s.bumpVersion();                            // joriy navbat taymerini to'xtatadi
        long token = s.getVoteToken();              // timeout belgisi (versiyadan mustaqil)
        s.setVoteDeadline(System.currentTimeMillis() + VOTE_MS);
        broadcastVote(s, "VOTE_STARTED");
        scheduler.schedule(() -> voteTimeout(s.getGameId(), token), VOTE_MS + 300);
        maybeFinishVote(s);                         // yakka odam (botlar bilan) bo'lsa darhol
    }

    private boolean maybeFinishVote(GameState s) {
        if (s.getVoteKind() == null || !s.voteComplete()) return false;
        String kind = s.getVoteKind(), by = s.getVoteBy();
        s.clearVote();
        if ("PAUSE".equals(kind)) doPause(s, by); else doResume(s);
        return true;
    }

    private synchronized void voteTimeout(String gameId, long token) {
        GameState s = games.get(gameId);
        if (s == null || s.getVoteKind() == null || s.getVoteToken() != token) return;
        broadcastVote(s, "VOTE_CANCELLED");
        s.clearVote();
        if (!s.isPaused()) armTimers(s);
    }

    private void doPause(GameState s, String by) {
        s.setPaused(true);
        s.clearVote();
        Player p = s.findPlayer(by);
        broadcastGameState(s, "PAUSED", Map.of("byName", p != null ? p.getUsername() : ""));
    }

    private void doResume(GameState s) {
        s.setPaused(false);
        s.clearVote();
        broadcastGameState(s, "RESUMED", Map.of());
    }

    private void broadcastVote(GameState s, String type) {
        Player by = s.getVoteBy() == null ? null : s.findPlayer(s.getVoteBy());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind",     s.getVoteKind());
        m.put("by",       s.getVoteBy());
        m.put("byName",   by != null ? by.getUsername() : "");
        m.put("yes",      new java.util.ArrayList<>(s.getVoteYes()));
        m.put("need",     s.votingHumans().stream().map(Player::getId).toList());
        m.put("deadline", s.getVoteDeadline());
        broadcast(s, GameMessage.of(type, s.getGameId(), m));
    }

    // ══════════════════════════════════════════
    //  10. STOLLAR: yaratish, tez o'yin, kirish, chiqish
    // ══════════════════════════════════════════

    public synchronized GameState createTable(User user, Integer maxPlayers, String speed,
                                              boolean privateTable, String password) {
        leaveCurrent(user.playerId());
        GameState s = newTable(normMax(maxPlayers), parseSpeed(speed), false);
        s.setPrivateTable(privateTable);
        if (password != null && !password.isBlank()) {
            String pw = password.trim();
            if (pw.length() > 32) throw new IllegalArgumentException("Parol juda uzun");
            s.setPasswordSalt(randomCode(8));
            s.setPasswordHash(hash(s.getPasswordSalt(), pw));
            s.setPrivateTable(true);
        }
        s.setOwnerId(user.playerId());
        seat(s, user);
        return s;
    }

    /** Tez o'yin: mos ochiq stolga o'tqazadi yoki yangisini ochadi */
    public synchronized GameState quickGame(User user, Integer maxPlayers) {
        String cur = tableOf.get(user.playerId());
        if (cur != null && games.containsKey(cur)
                && games.get(cur).getPhase() != GameState.Phase.GAME_END) {
            // allaqachon stolda — o'sha stolga qaytaramiz
            GameState s = games.get(cur);
            reconnect(s, user.playerId());
            return s;
        }
        leaveCurrent(user.playerId());
        Integer want = maxPlayers == null ? null : normMax(maxPlayers);
        GameState s = games.values().stream()
                .filter(g -> g.isQuick() && g.getPhase() == GameState.Phase.WAITING && !g.isFull())
                .filter(g -> want == null || g.getMaxPlayers() == want)
                .max(Comparator.comparingInt((GameState g) -> g.getPlayers().size())
                        .thenComparing(GameState::getCreatedAt, Comparator.reverseOrder()))
                .orElse(null);
        if (s == null) {
            s = newTable(want == null ? 4 : want, GameState.Speed.NORMAL, true);
            s.setOwnerId(user.playerId());
        }
        seat(s, user);
        return s;
    }

    /**
     * Mashq o'yini: o'yinchi va {@code players - 1} ta bot, sekin navbat, darhol boshlanadi.
     * Natija, statistika va tangalar yozilmaydi; o'yinchi "Maslahat" so'rashi mumkin.
     */
    public synchronized GameState practiceGame(User user, Integer players) {
        int n = players == null ? 2 : normMax(players);
        leaveCurrent(user.playerId());
        GameState s = newTable(n, GameState.Speed.SLOW, false);
        s.setPrivateTable(true);
        s.setPractice(true);
        s.setOwnerId(user.playerId());
        seat(s, user);
        while (!s.isFull()) addBotTo(s);
        startRound(s);
        return s;
    }

    /** Mashq o'yinida: joriy holatda eng yaxshi yurish va sababi (bot strategiyasi asosida) */
    public synchronized Map<String, Object> hint(String gameId, String playerId) {
        GameState s = getGame(gameId);
        if (!s.isPractice()) throw new IllegalStateException("Maslahat faqat mashq o'yinida");
        if (s.getPhase() != GameState.Phase.PLAYING) throw new IllegalStateException("O'yin faol emas!");
        Player me = s.findPlayer(playerId);
        if (me == null) throw new IllegalStateException("Siz bu stolda emassiz");
        if (s.getCurrentPlayer() != me) throw new IllegalStateException("Siz navbatda emassiz!");
        BotStrategy.Move mv = BotStrategy.decide(s, me);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", mv.kind().name());
        if (mv.card() != null) {
            m.put("cardSuit", mv.card().getSuit().name());
            m.put("cardRank", mv.card().getRank().name());
        }
        if (mv.chosenSuit() != null) m.put("chosenSuit", mv.chosenSuit().name());
        m.put("reason", BotStrategy.reason(s, me, mv));
        sendToPlayer(playerId, GameMessage.of("HINT", gameId, m));
        return m;
    }

    public synchronized GameState joinTable(User user, String gameId, String password, String invite) {
        GameState s = getGame(gameId);
        if (s.findPlayer(user.playerId()) != null) {   // o'z stoliga qaytish
            String cur = tableOf.get(user.playerId());
            if (cur != null && !cur.equals(s.getGameId())) {
                // Boshqa AKTIV o'yinda bo'lsa — pauzaga qo'yib ketilgan o'yinga qaytib bo'lmaydi
                GameState curGame = games.get(cur);
                if (curGame != null && (curGame.getPhase() == GameState.Phase.PLAYING
                        || curGame.getPhase() == GameState.Phase.ROUND_END))
                    throw new IllegalStateException("Joriy o'yiningiz tugamaguncha pauzadagi o'yinga qaytib bo'lmaydi — iltimos kuting");
                leaveCurrent(user.playerId());
            }
            tableOf.put(user.playerId(), s.getGameId());
            reconnect(s, user.playerId());
            return s;
        }
        if (s.getPhase() != GameState.Phase.WAITING)
            throw new IllegalStateException("Bu stolda o'yin allaqachon boshlangan");
        if (s.isFull())
            throw new IllegalStateException("Stol to'liq (" + s.getMaxPlayers() + " o'yinchi)");
        if (s.getPasswordHash() != null) {
            boolean byInvite = invite != null && invite.equals(s.getInviteKey());
            boolean byPassword = password != null && hash(s.getPasswordSalt(), password.trim()).equals(s.getPasswordHash());
            if (!byInvite && !byPassword)
                throw new IllegalArgumentException(password == null || password.isBlank()
                        ? "PASSWORD_REQUIRED" : "Parol noto'g'ri");
        }
        leaveCurrent(user.playerId());
        seat(s, user);
        return s;
    }

    public synchronized void leaveTable(String playerId) {
        leaveCurrent(playerId);
        sendToPlayer(playerId, GameMessage.of("TABLE_LEFT", null, Map.of()));
    }

    public synchronized void addBot(String gameId, String requesterId) {
        GameState s = getGame(gameId);
        requireOwner(s, requesterId);
        if (s.getPhase() != GameState.Phase.WAITING) throw new IllegalStateException("O'yin boshlangan");
        if (s.isFull()) throw new IllegalStateException("Stol to'liq");
        addBotTo(s);
        broadcastLobby(s);
    }

    public synchronized void removeBot(String gameId, String requesterId, String botId) {
        GameState s = getGame(gameId);
        requireOwner(s, requesterId);
        if (s.getPhase() != GameState.Phase.WAITING) throw new IllegalStateException("O'yin boshlangan");
        Player b = s.findPlayer(botId);
        if (b == null || !b.isBot()) throw new IllegalArgumentException("Bot topilmadi");
        s.getPlayers().remove(b);
        broadcastLobby(s);
    }

    /** O'yin tugagach shu stolda yangi o'yin (ballar 0 dan) */
    public synchronized void newGame(String gameId, String requesterId) {
        GameState s = getGame(gameId);
        if (s.getPhase() != GameState.Phase.GAME_END) throw new IllegalStateException("O'yin hali tugamagan");
        if (!s.isQuick()) requireOwner(s, requesterId);
        else if (s.findPlayer(requesterId) == null) throw new IllegalStateException("Siz bu stolda emassiz");
        // chiqib ketgan odamlar stoldan olinadi
        s.getPlayers().removeIf(p -> !p.isBot() && !p.getId().equals(requesterId) && !p.isConnected());
        s.getPlayers().forEach(p -> {
            p.setTotalScore(0); p.getHand().clear(); p.setReady(false); p.setMissedTurns(0);
            p.setEliminated(false); p.setFinishPlace(0);
            p.resetGameStats();
        });
        s.getEliminationOrder().clear();
        s.setPhase(GameState.Phase.WAITING);
        s.setRoundNumber(0);
        s.setDealerIndex(0);
        s.setWinnerId(null);
        s.setResultSaved(false);
        s.setTurnDeadline(0);
        s.setNextRoundAt(0);
        s.setOwnerId(requesterId);
        s.bumpVersion();
        broadcastLobby(s);
        if (s.isQuick()) armQuickStart(s);
    }

    /** Ochiq (yopiq bo'lmagan) va o'rni bor stollar */
    public synchronized List<Map<String, Object>> listTables(Integer maxPlayers, String speed) {
        GameState.Speed sp = speed == null || speed.isBlank() ? null : parseSpeed(speed);
        List<GameState> snapshot = new ArrayList<>(games.values());
        return snapshot.stream()
                .filter(g -> !g.isPrivateTable() && g.getPhase() == GameState.Phase.WAITING && !g.isFull())
                .filter(g -> maxPlayers == null || g.getMaxPlayers() == maxPlayers)
                .filter(g -> sp == null || g.getSpeed() == sp)
                .sorted(Comparator.comparingLong(GameState::getCreatedAt).reversed())
                .limit(50)
                .map(g -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("gameId", g.getGameId());
                    m.put("players", g.getPlayers().size());
                    m.put("maxPlayers", g.getMaxPlayers());
                    m.put("speed", g.getSpeed().name());
                    m.put("turnSeconds", g.getSpeed().seconds);
                    m.put("quick", g.isQuick());
                    m.put("owner", Optional.ofNullable(g.findPlayer(g.getOwnerId()))
                            .map(Player::getUsername).orElse(""));
                    return m;
                }).toList();
    }

    // ── ichki ──

    private GameState newTable(int maxPlayers, GameState.Speed speed, boolean quick) {
        String code;
        do { code = randomCode(6); } while (games.containsKey(code));
        GameState s = new GameState();
        s.setGameId(code);
        s.setMaxPlayers(maxPlayers);
        s.setSpeed(speed);
        s.setQuick(quick);
        s.setInviteKey(randomCode(10));
        games.put(code, s);
        log.info("Yangi stol: {} ({} o'yinchi, {}{})", code, maxPlayers, speed, quick ? ", tez o'yin" : "");
        return s;
    }

    private void seat(GameState s, User user) {
        Player p = new Player(user.playerId(), user.displayName());
        p.setPhotoUrl(user.photoUrl());
        s.getPlayers().add(p);
        tableOf.put(user.playerId(), s.getGameId());
        emptySince.remove(s.getGameId());
        s.bumpVersion();
        sendToPlayer(user.playerId(), GameMessage.of("TABLE_JOINED", s.getGameId(), buildTableData(s, true)));
        broadcastLobby(s);
        if (s.isQuick()) {
            if (s.isFull()) startRound(s);
            else armQuickStart(s);
        }
    }

    private void armQuickStart(GameState s) {
        if (s.getQuickStartAt() > 0) return;
        s.setQuickStartAt(System.currentTimeMillis() + quickFillMs);
        String id = s.getGameId();
        long v = s.getCreatedAt();
        scheduler.schedule(() -> quickFill(id, v), quickFillMs);
        broadcastLobby(s);
    }

    /** Tez o'yin: vaqt tugadi — bot QO'SHMAYMIZ. Yetarli haqiqiy o'yinchi bo'lsa boshlaymiz,
     *  bo'lmasa kimdir qo'shilguncha kutamiz. */
    private synchronized void quickFill(String gameId, long createdAt) {
        GameState s = games.get(gameId);
        if (s == null || s.getCreatedAt() != createdAt || !s.isQuick()
                || s.getPhase() != GameState.Phase.WAITING) return;
        if (s.connectedHumanCount() == 0) return;
        if (System.currentTimeMillis() + 50 < s.getQuickStartAt()) {   // vaqt surilgan
            scheduler.schedule(() -> quickFill(gameId, createdAt), s.getQuickStartAt() - System.currentTimeMillis());
            return;
        }
        if (s.connectedHumanCount() >= 2) {
            startRound(s);                 // yetarli o'yinchi — botsiz boshlaymiz (bo'sh joylar qoladi)
        } else {
            s.setQuickStartAt(System.currentTimeMillis() + quickFillMs);   // yolg'iz — kutaveramiz
            scheduler.schedule(() -> quickFill(gameId, createdAt), quickFillMs);
            broadcastLobby(s);
        }
    }

    private void addBotTo(GameState s) {
        Set<String> used = new HashSet<>();
        s.getPlayers().forEach(p -> used.add(p.getUsername()));
        String name = Arrays.stream(BOT_NAMES).filter(n -> !used.contains(n)).findFirst()
                .orElse("Bot " + (botCounter + 1));
        s.getPlayers().add(Player.bot("bot-" + (++botCounter), name));
        s.bumpVersion();
    }

    /** O'yinchini hozirgi stolidan chiqaradi */
    private void leaveCurrent(String playerId) {
        String gameId = tableOf.remove(playerId);
        if (gameId == null) return;
        GameState s = games.get(gameId);
        if (s == null) return;
        Player p = s.findPlayer(playerId);
        if (p == null) return;

        if (s.getPhase() == GameState.Phase.WAITING || s.getPhase() == GameState.Phase.GAME_END) {
            s.getPlayers().remove(p);
        } else {
            // O'yin ketyapti — o'rniga kompyuter o'ynaydi
            p.setConnected(false);
        }
        if (playerId.equals(s.getOwnerId())) {
            s.setOwnerId(s.getPlayers().stream().filter(x -> !x.isBot() && x.isConnected())
                    .map(Player::getId).findFirst().orElse(null));
        }
        log.info("[{}] {} stoldan chiqdi", gameId, p.getUsername());
        if (s.humanCount() == 0 || (s.getPhase() != GameState.Phase.PLAYING
                && s.getPhase() != GameState.Phase.ROUND_END && s.connectedHumanCount() == 0)) {
            games.remove(gameId);
            emptySince.remove(gameId);
            log.info("[{}] stol yopildi", gameId);
            return;
        }
        s.bumpVersion();
        if (s.getPhase() == GameState.Phase.WAITING || s.getPhase() == GameState.Phase.GAME_END) broadcastLobby(s);
        else if (s.getPhase() == GameState.Phase.PLAYING) broadcastGameState(s, "PLAYER_LEFT", Map.of("playerId", playerId));
    }

    private void requireOwner(GameState s, String requesterId) {
        if (!Objects.equals(s.getOwnerId(), requesterId))
            throw new IllegalStateException("Buni faqat stol egasi qila oladi");
    }

    private static int normMax(Integer m) {
        if (m == null) return 4;
        if (m < 2 || m > 6) throw new IllegalArgumentException("O'yinchilar soni 2–6 bo'lishi kerak");
        return m;
    }

    private static GameState.Speed parseSpeed(String s) {
        if (s == null || s.isBlank()) return GameState.Speed.NORMAL;
        try { return GameState.Speed.valueOf(s.trim().toUpperCase()); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("Tezlik noto'g'ri: " + s); }
    }

    static String randomCode(int len) {
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        return sb.toString();
    }

    private static String hash(String salt, String password) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256")
                    .digest((salt + ":" + password).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    // ══════════════════════════════════════════
    //  11. ULANISH / UZILISH
    // ══════════════════════════════════════════

    /** Kirgan zahoti: stolda bo'lsa holat qayta yuboriladi */
    public synchronized void onConnect(User user) {
        String gameId = tableOf.get(user.playerId());
        if (gameId == null) return;
        GameState s = games.get(gameId);
        if (s == null || s.findPlayer(user.playerId()) == null) { tableOf.remove(user.playerId()); return; }
        reconnect(s, user.playerId());
    }

    public synchronized void onDisconnect(String playerId) {
        String gameId = tableOf.get(playerId);
        if (gameId == null) return;
        GameState s = games.get(gameId);
        if (s == null) return;
        Player p = s.findPlayer(playerId);
        if (p == null) return;
        p.setConnected(false);
        // ovoz berish paytida kerakli odam uzilsa — qolganlar bo'yicha qayta tekshiramiz
        if (s.getVoteKind() != null && !maybeFinishVote(s)) broadcastVote(s, "VOTE_UPDATE");
        if (s.getPhase() == GameState.Phase.WAITING || s.getPhase() == GameState.Phase.GAME_END) {
            // Kutish xonasida — 10 s ichida qaytmasa joy bo'shatiladi (sahifa yangilanishi uchun)
            broadcastLobby(s);
            scheduler.schedule(() -> dropIfStillAway(gameId, playerId), 10_000);
            return;
        }
        log.info("[{}] {} uzildi", gameId, p.getUsername());
        if (s.getPhase() == GameState.Phase.PLAYING)
            broadcastGameState(s, "PLAYER_LEFT", Map.of("playerId", playerId));
    }

    private synchronized void dropIfStillAway(String gameId, String playerId) {
        GameState s = games.get(gameId);
        if (s == null || !gameId.equals(tableOf.get(playerId))) return;
        if (s.getPhase() != GameState.Phase.WAITING && s.getPhase() != GameState.Phase.GAME_END) return;
        Player p = s.findPlayer(playerId);
        if (p != null && !p.isConnected()) leaveCurrent(playerId);
    }

    /** O'yinchi qaytdi: ulangan deb belgilash va to'liq holatni yuborish */
    private void reconnect(GameState s, String playerId) {
        Player p = s.findPlayer(playerId);
        if (p == null) return;
        p.setConnected(true);
        p.setMissedTurns(0);
        emptySince.remove(s.getGameId());
        sendToPlayer(playerId, GameMessage.of("TABLE_JOINED", s.getGameId(), buildTableData(s, true)));
        switch (s.getPhase()) {
            case WAITING, GAME_END -> broadcastLobby(s);
            case PLAYING -> {
                armTimers(s);
                Map<String, Object> m = buildStatePayload(s, p);
                sendToPlayer(playerId, GameMessage.of("SYNC", s.getGameId(), m));
                broadcastGameState(s, "PLAYER_BACK", Map.of("playerId", playerId));
            }
            case ROUND_END -> {
                Map<String, Object> m = buildStatePayload(s, p);
                m.put("nextRoundAt", s.getNextRoundAt());
                m.put("totalScores", buildTotalScores(s));
                // qayta ulanganda ham stolda ochilgan kartalar ko'rinsin
                Map<String, Object> hands = new LinkedHashMap<>();
                for (Player x : s.getPlayers()) hands.put(x.getId(), buildHandData(x));
                m.put("hands", hands);
                m.put("roundScores", s.getLastRoundScores());
                m.put("winnerId", s.getWinnerId());
                sendToPlayer(playerId, GameMessage.of("SYNC", s.getGameId(), m));
                // hamma chiqib ketgan paytda avtomatik raund to'xtagan bo'lishi mumkin
                if (System.currentTimeMillis() >= s.getNextRoundAt()) {
                    int round = s.getRoundNumber();
                    s.setNextRoundAt(System.currentTimeMillis() + 3000);
                    scheduler.schedule(() -> autoNextRound(s.getGameId(), round), 3000);
                }
            }
        }
    }

    /** O'yinchi o'zi biror harakat qildi — "kompyuter o'ynayapti" rejimidan chiqadi */
    private void humanActed(GameState state, String playerId) {
        if (state.isPaused())
            throw new IllegalStateException("O'yin pauzada — avval davom ettiring");
        if (state.getVoteKind() != null)
            throw new IllegalStateException("Ovoz berish davom etmoqda — biroz kuting");
        state.setSkipRun(0);   // odam harakat qildi — patt hisoblagichi nolga
        Player p = state.findPlayer(playerId);
        if (p != null && !p.isBot()) { p.setMissedTurns(0); p.setConnected(true); }
    }

    /** "Qaytdim" tugmasi */
    public synchronized void imBack(String gameId, String playerId) {
        GameState s = getGame(gameId);
        Player p = s.findPlayer(playerId);
        if (p == null) return;
        p.setMissedTurns(0);
        p.setConnected(true);
        if (s.getPhase() == GameState.Phase.PLAYING) broadcastGameState(s, "PLAYER_BACK", Map.of("playerId", playerId));
    }

    // ══════════════════════════════════════════
    //  12. NAVBAT TAYMERI VA BOT
    // ══════════════════════════════════════════

    /**
     * Har holat o'zgarishida: joriy navbat uchun taymer qo'yiladi.
     *  - bot → botDelay dan keyin bitta qadam;
     *  - uzilgan odam → 5 s kutib, o'rniga to'liq navbat o'ynaladi;
     *  - 2 marta vaqti tugagan odam → 2 s;
     *  - oddiy odam → stol tezligi (15/30/60 s), tugasa o'rniga o'ynaladi.
     * Stolda ulangan odam qolmasa taymer qo'yilmaydi (o'yin pauzada).
     */
    private void armTimers(GameState state) {
        long v = state.bumpVersion();
        if (state.getPhase() != GameState.Phase.PLAYING || state.getPlayers().isEmpty() || state.isFrozen()) {
            state.setTurnDeadline(0);
            return;
        }
        Player cur = state.getCurrentPlayer();
        long delay;
        if (cur.isBot()) delay = botDelayMs;
        else if (!cur.isConnected()) delay = DISCONNECTED_GRACE_MS;
        else if (cur.getMissedTurns() >= 2) delay = 2_000;
        else delay = state.getSpeed().seconds * 1000L;

        state.setTurnDeadline(cur.isBot() ? 0 : System.currentTimeMillis() + delay);
        if (state.connectedHumanCount() == 0) return;
        String gameId = state.getGameId();
        scheduler.schedule(() -> onTurnTimer(gameId, v), delay + (cur.isBot() ? 0 : 250));
    }

    private synchronized void onTurnTimer(String gameId, long version) {
        GameState s = games.get(gameId);
        if (s == null || s.getVersion() != version || s.getPhase() != GameState.Phase.PLAYING) return;
        Player cur = s.getCurrentPlayer();
        if (cur.isBot()) {
            botStep(s, cur);
            return;
        }
        // Odam: vaqti tugadi — o'rniga O'YNAMAYMIZ, navbatni o'tkazib yuboramiz
        cur.setMissedTurns(cur.getMissedTurns() + 1);
        log.debug("[{}] {} vaqti tugadi ({}-marta)", gameId, cur.getUsername(), cur.getMissedTurns());

        // 3 marta ketma-ket yurmadi — o'yindan chiqariladi, o'yin davom etadi
        if (cur.getMissedTurns() >= MAX_MISSED_TURNS) {
            chiqarPassiv(s, cur);
            return;
        }
        sendToPlayer(cur.getId(), GameMessage.of("AUTO_MOVE", gameId, Map.of(
                "message", "Vaqtingiz tugadi — navbat o'tkazildi")));
        skipTurn(s, cur);
    }

    /**
     * Vaqt tugaganda: o'yinchi o'rniga karta o'ynalmaydi. Faqat navbat o'tkaziladi.
     * Jarima bo'lsa — uni o'tkazib bo'lmaydi, majburiy olinadi (aks holda o'yin to'xtaydi).
     * Hamma ketma-ket o'tkazaversa (patt) — stol pauzaga olinadi.
     */
    private void skipTurn(GameState s, Player p) {
        if (s.isPenaltyActive()) { doDrawCard(s, p.getId()); return; }  // jarimani o'tkazib bo'lmaydi
        int limit = Math.max(s.getPlayers().size() * 3, 3);
        if (s.getSkipRun() + 1 >= limit) {       // hamma passiv — stolni pauzaga olamiz (cheksiz aylanmasin)
            s.setTurnDeadline(0);
            log.info("[{}] hamma o'yinchi passiv — stol pauzada", s.getGameId());
            return;
        }
        s.setSkipRun(s.getSkipRun() + 1);
        s.nextTurn();
        broadcastGameState(s, "TURN_PASSED", Map.of("playerId", p.getId(), "skipped", true));
    }

    /**
     * O'yinchi {@link #MAX_MISSED_TURNS} marta ketma-ket yurmadi — o'yindan chiqariladi.
     * Qo'lidagi kartalar dekaga qaytib, yangi kartalar bilan aralashadi; o'yin qolganlar
     * bilan davom etadi. 2 tadan kam o'yinchi qolsa yoki odam qolmasa — o'yin yakunlanadi.
     * Faqat navbatdagi (joriy) o'yinchi uchun chaqiriladi.
     */
    private void chiqarPassiv(GameState s, Player p) {
        List<Player> players = s.getPlayers();
        int idx = players.indexOf(p);
        if (idx < 0) return;

        // Kartalarini dekaga qaytaramiz (aralashtirib — yangi kartalar qatoriga)
        if (!p.getHand().isEmpty()) {
            s.getDeck().refillFrom(new ArrayList<>(p.getHand()));
            p.getHand().clear();
        }
        // Unda jarima qolgan bo'lsa — bekor qilinadi (o'yinchi o'zi chiqib ketdi)
        if (s.isPenaltyActive()) s.clearPenalty();
        s.clearQueenState();

        players.remove(idx);
        tableOf.remove(p.getId(), s.getGameId());
        log.info("[{}] {} {} marta yurmadi — o'yindan chiqarildi", s.getGameId(), p.getUsername(), MAX_MISSED_TURNS);

        // Chiqarilgan o'yinchiga xabar (menyuga qaytadi)
        sendToPlayer(p.getId(), GameMessage.of("KICKED", s.getGameId(), Map.of(
                "reason", MAX_MISSED_TURNS + " marta yurmadingiz — o'yindan chiqarildingiz")));

        // Egasi chiqsa — yangi ega
        if (p.getId().equals(s.getOwnerId())) {
            s.setOwnerId(players.stream().filter(x -> !x.isBot() && x.isConnected())
                    .map(Player::getId).findFirst().orElse(null));
        }

        // Reyting: tashlab ketgan mag'lub sanalib, elosi qolgan odamlarga o'tadi
        // (mashq o'yini bundan mustasno — statistika yozilmaydi)
        if (!s.isPractice()) {
            for (GameEndListener l : gameEndListeners) {
                try { l.playerAbandoned(s, p); }
                catch (Exception e) { log.warn("[{}] tashlab ketish xabari: {}", s.getGameId(), e.getMessage()); }
            }
        }

        // Odam qolmadi — stolni yopamiz
        if (s.humanCount() == 0) {
            games.remove(s.getGameId());
            emptySince.remove(s.getGameId());
            players.forEach(x -> tableOf.remove(x.getId(), s.getGameId()));
            log.info("[{}] odam qolmadi — stol yopildi", s.getGameId());
            return;
        }

        // Navbat: chiqarilgan o'yinchidan keyingi faol o'yinchiga o'tadi (ro'yxat siljidi)
        if (s.getCurrentPlayerIndex() >= players.size()) s.setCurrentPlayerIndex(0);
        if (!players.isEmpty() && players.get(s.getCurrentPlayerIndex()).isEliminated())
            s.setCurrentPlayerIndex(s.nextActiveIndex(s.getCurrentPlayerIndex()));
        s.setCurrentPlayerDrew(false);
        s.setSkipRun(0);

        // Bitta faol o'yinchi qoldi — o'yin tugaydi
        if (s.activeCount() < 2) { endGame(s); return; }

        broadcastGameState(s, "PLAYER_KICKED", Map.of(
                "playerId", p.getId(),
                "username", p.getUsername()));
    }

    /** Bot (yoki odam o'rniga) bitta qoidaga mos qadam */
    void botStep(GameState s, Player p) {
        BotStrategy.Move m = BotStrategy.decide(s, p);
        try {
            switch (m.kind()) {
                case PLAY -> doPlayCard(s, p.getId(), m.card(), m.chosenSuit());
                case DRAW -> doDrawCard(s, p.getId());
                case PASS -> doPassTurn(s, p.getId());
            }
        } catch (RuntimeException e) {
            // Strategiya xato qilsa ham o'yin to'xtamasin: olish yoki o'tkazish
            log.warn("[{}] bot yurishi rad etildi ({}): {}", s.getGameId(), m, e.getMessage());
            if (!s.isCurrentPlayerDrew() || s.isPenaltyActive()) doDrawCard(s, p.getId());
            else doPassTurn(s, p.getId());
        }
    }

    /** Testlar uchun: joriy navbatdagi o'yinchi o'rniga bitta qadam */
    synchronized void botStepForTest(String gameId) {
        GameState s = getGame(gameId);
        botStep(s, s.getCurrentPlayer());
    }

    // ══════════════════════════════════════════
    //  13. TOZALASH
    // ══════════════════════════════════════════

    @Scheduled(fixedDelay = 30_000)
    public synchronized void cleanup() {
        long now = System.currentTimeMillis();
        for (GameState s : new ArrayList<>(games.values())) {
            if (s.connectedHumanCount() > 0) { emptySince.remove(s.getGameId()); continue; }
            long since = emptySince.computeIfAbsent(s.getGameId(), k -> now);
            if (now - since > EMPTY_TABLE_TTL_MS) {
                games.remove(s.getGameId());
                emptySince.remove(s.getGameId());
                s.getPlayers().forEach(p -> tableOf.remove(p.getId(), s.getGameId()));
                log.info("[{}] bo'sh stol o'chirildi", s.getGameId());
            }
        }
    }

    public int tableCount() { return games.size(); }
}
