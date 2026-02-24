package com.example.game108.model;

import lombok.Data;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    // ══ yordamchi ══

    public Player getCurrentPlayer() { return players.get(currentPlayerIndex); }

    public void nextTurn() {
        currentPlayerIndex = (currentPlayerIndex + 1) % players.size();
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
    private Set<String> playersWhoDrew = new HashSet<>();
}