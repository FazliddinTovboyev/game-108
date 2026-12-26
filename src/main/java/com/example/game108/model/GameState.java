package com.example.game108.model;

import lombok.Data;
import java.util.ArrayList;
import java.util.List;

@Data
public class GameState {

    public enum Phase { WAITING, PLAYING, ROUND_END, GAME_END }

    // ── asosiy ──
    private String     gameId;
    private Phase      phase          = Phase.WAITING;
    private List<Player> players      = new ArrayList<>();
    private Deck       deck           = new Deck();
    private List<Card> discardPile    = new ArrayList<>();

    // ── navbat ──
    private int  currentPlayerIndex  = 0;
    private int  dealerIndex         = 0;
    private int  roundNumber         = 0;
    private int  skipRun             = 0;   // ketma-ket avtomatik o'tkazishlar (patt holatiga qarshi)

    /**
     * Joriy o'yinchi shu navbatda yerdan karta oldimi.
     * Navbatda faqat 1 ta karta olinadi; "Yo'q" (pass) faqat karta olingandan keyin.
     * Navbat almashganda yoki karta yurilganda (masalan, 8 dan keyin) qayta false bo'ladi.
     */
    private boolean currentPlayerDrew = false;

    // ── maydon ──
    private Card topCard             = null;

    // ── penalty ──
    private PenaltyType penaltyType  = PenaltyType.NONE;
    private int         penaltyCount = 0;

    // ── dama ──
    private boolean    queenActive   = false;
    private Card.Suit  chosenSuit    = null;   // dama tanlaganidan so'ng

    // ── g'olib ──
    private String     winnerId      = null;
    /** 108 ga yetib chiqarilgan o'yinchilar id'si — chiqish tartibida (birinchi chiqqan — oldinda) */
    private List<String> eliminationOrder = new ArrayList<>();
    /** oxirgi raundda har o'yinchi olgan ball (qayta ulanganda ko'rsatish uchun) */
    private java.util.Map<String, Integer> lastRoundScores = new java.util.LinkedHashMap<>();

    // ══ stol sozlamalari ══
    public enum Speed {
        FAST(15), NORMAL(30), SLOW(60);
        public final int seconds;
        Speed(int s) { this.seconds = s; }
    }

    private String  ownerId;                 // stolni yaratgan (yoki hozirgi egasi)
    private int     maxPlayers    = 4;       // 2–6
    private Speed   speed         = Speed.NORMAL;
    private boolean privateTable  = false;   // ro'yxatda ko'rinmaydi, parol yoki taklif kerak
    private String  passwordHash  = null;    // SHA-256(salt + parol), hex
    private String  passwordSalt  = null;
    private String  inviteKey     = null;    // havoladagi kalit — parolsiz kirish
    private boolean quick         = false;   // "Tez o'yin" stoli: to'lsa yoki vaqt o'tsa o'zi boshlanadi
    /** Mashq o'yini: faqat botlar bilan, maslahat bor, statistika/tanga yozilmaydi */
    private boolean practice      = false;
    private long    createdAt     = System.currentTimeMillis();
    private long    lastActivity  = System.currentTimeMillis();

    // ══ vaqt (taymerlar) ══
    /** Har o'zgarishda oshadi — rejalashtirilgan vazifa eskirganini bilish uchun */
    private long    version       = 0;
    private long    turnDeadline  = 0;       // joriy navbat tugash vaqti (epoch ms)
    private long    nextRoundAt   = 0;       // keyingi raund avtomatik boshlanish vaqti
    private long    quickStartAt  = 0;       // tez o'yin bot bilan to'ldirilib boshlanish vaqti
    private boolean resultSaved   = false;

    // ══ pauza (hamma rozi bo'lsa) ══
    /** O'yin pauzada — taymer to'xtaydi, karta o'ynab bo'lmaydi */
    private boolean paused = false;
    /** Joriy ovoz berish turi: "PAUSE" | "RESUME" | null */
    private String  voteKind = null;
    /** Ovozni boshlagan o'yinchi */
    private String  voteBy = null;
    /** Rozilik bergan o'yinchilar id'si */
    private final java.util.Set<String> voteYes = new java.util.LinkedHashSet<>();
    /** Ovoz berish tugash vaqti (timeout) */
    private long    voteDeadline = 0;
    /** Ovoz belgisi — eskirgan timeout'ni bekor qilish uchun (versiyadan mustaqil) */
    private long    voteToken = 0;

    public void clearVote() {
        voteKind = null; voteBy = null; voteYes.clear(); voteDeadline = 0; voteToken++;
    }
    /** O'yin to'xtatilganmi (pauza yoki ovoz berish davom etmoqda) */
    public boolean isFrozen() { return paused || voteKind != null; }
    /** Ovoz bera oladigan odamlar (ulangan, bot emas) */
    public List<Player> votingHumans() {
        return players.stream().filter(p -> !p.isBot() && p.isConnected()).toList();
    }
    /** Barcha ovoz beruvchilar rozi bo'ldimi */
    public boolean voteComplete() {
        for (Player p : votingHumans()) if (!voteYes.contains(p.getId())) return false;
        return true;
    }

    public long bumpVersion() {
        lastActivity = System.currentTimeMillis();
        return ++version;
    }

    public long humanCount() {
        return players.stream().filter(p -> !p.isBot()).count();
    }

    public long connectedHumanCount() {
        return players.stream().filter(p -> !p.isBot() && p.isConnected()).count();
    }

    public boolean isFull() { return players.size() >= maxPlayers; }

    // ══ yordamchi ══

    public Player getCurrentPlayer() { return players.get(currentPlayerIndex); }

    /** Chiqmagan (tomoshabin bo'lmagan) o'yinchilar soni */
    public long activeCount() {
        return players.stream().filter(p -> !p.isEliminated()).count();
    }

    /** {@code from} dan keyingi birinchi faol (chiqmagan) o'yinchi indeksi */
    public int nextActiveIndex(int from) {
        int i = from;
        for (int k = 0; k < players.size(); k++) {
            i = (i + 1) % players.size();
            if (!players.get(i).isEliminated()) return i;
        }
        return from;   // boshqa faol yo'q
    }

    public void nextTurn() {
        currentPlayerIndex = nextActiveIndex(currentPlayerIndex);
        currentPlayerDrew  = false;
    }

    /** Navbatni boshqa o'yinchiga to'g'ridan-to'g'ri berish (raund boshi) */
    public void setTurnTo(int index) {
        currentPlayerIndex = index;
        currentPlayerDrew  = false;
    }

    /** Tuz: ikki qadam oldinga (bir o'yinchi skip) */
    public void skipOneTurn() {
        nextTurn();
        nextTurn();
    }

    public void placeCard(Card card) {
        discardPile.add(card);
        topCard = card;
    }

    public void clearPenalty() {
        penaltyType  = PenaltyType.NONE;
        penaltyCount = 0;
    }

    public void clearQueenState() {
        queenActive  = false;
        chosenSuit   = null;
    }

    public boolean isPenaltyActive() {
        return penaltyType != PenaltyType.NONE && penaltyCount > 0;
    }

    /** Deka tugasa discard pile dan qayta to'ldiradi */
    public boolean reshuffleIfNeeded() {
        if (!deck.isEmpty()) return false;

        // discardPile da topCard dan boshqa karta bo'lsa — reshuffle
        // topCard discard pile ning oxirgi elementi
        if (discardPile.size() <= 1) {
            // Hech narsa yo'q — reshuffle mumkin emas
            return false;
        }

        // Oxirgi kartani (topCard) saqlab qolamiz
        Card keepCard = discardPile.get(discardPile.size() - 1);

        // Qolgan kartalarni dekaga qaytaramiz
        List<Card> toReshuffle = new ArrayList<>(discardPile.subList(0, discardPile.size() - 1));
        deck.refillFrom(toReshuffle);

        // discardPile ni tozalab, faqat topCard qoldiramiz
        discardPile.clear();
        discardPile.add(keepCard);

        return true;
    }

    public Player findPlayer(String playerId) {
        return players.stream().filter(p -> p.getId().equals(playerId)).findFirst().orElse(null);
    }

    public int deckSize() { return deck.size(); }
}