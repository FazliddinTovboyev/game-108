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
    public void reshuffleIfNeeded() {
        if (deck.isEmpty() && discardPile.size() > 1) {
            Card last = discardPile.remove(discardPile.size() - 1);
            deck.refillFrom(discardPile);
            discardPile.clear();
            discardPile.add(last);
        }
    }

    public Player findPlayer(String playerId) {
        return players.stream().filter(p -> p.getId().equals(playerId)).findFirst().orElse(null);
    }

    public int deckSize() { return deck.size(); }
    private Set<String> playersWhoDrew = new HashSet<>();
}