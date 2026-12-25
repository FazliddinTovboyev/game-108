package com.example.game108.model;

import lombok.Data;
import java.util.ArrayList;
import java.util.List;

@Data
public class Player {

    private String id;
    private String username;
    private List<Card> hand = new ArrayList<>();
    private int totalScore  = 0;
    private boolean connected = true;
    private boolean bot       = false;   // kompyuter o'yinchisi
    private String  photoUrl  = null;
    /** Raund oxirida "Tayyor" bosganmi */
    private boolean ready     = false;
    /** Ketma-ket vaqti tugagan navbatlar (ko'p bo'lsa bot o'ynaydi, o'zi yursa 0) */
    private int     missedTurns = 0;
    /** 108 ga yetib o'yindan chiqdi — endi tomoshabin (karta olmaydi, navbat kelmaydi) */
    private boolean eliminated = false;
    /** Yakuniy o'rin (1 = g'olib); 0 = hali belgilanmagan */
    private int     finishPlace = 0;

    // ── shu o'yindagi statistika (o'yin tugaganda profilga qo'shiladi) ──
    private int roundsWon = 0;
    private int queenFinishes = 0;
    private int spadesQueenFinishes = 0;
    private int resets107 = 0;
    private int spadesKings = 0;

    public void resetGameStats() {
        roundsWon = 0; queenFinishes = 0; spadesQueenFinishes = 0; resets107 = 0; spadesKings = 0;
    }

    public Player(String id, String username) {
        this.id = id;
        this.username = username;
    }

    public static Player bot(String id, String name) {
        Player p = new Player(id, name);
        p.bot = true;
        return p;
    }

    /** Uning o'rniga kompyuter yuradimi: bot, uzilgan yoki 2 marta ketma-ket vaqti tugagan */
    public boolean isAutoPlayed() {
        return bot || !connected || missedTurns >= 2;
    }

    public void addCard(Card c)          { hand.add(c); }
    public void addCards(List<Card> cs)  { hand.addAll(cs); }

    public boolean removeCard(Card card) {
        return hand.removeIf(c ->
                c.getSuit() == card.getSuit() && c.getRank() == card.getRank());
    }

    public boolean hasCard(Card card) {
        return hand.stream().anyMatch(c ->
                c.getSuit() == card.getSuit() && c.getRank() == card.getRank());
    }

    public boolean hasPlayableCard(Card top, PenaltyType penalty, Card.Suit chosenSuit) {
        return hand.stream().anyMatch(c -> isCardPlayable(c, top, penalty, chosenSuit));
    }

    public static boolean isCardPlayable(Card c, Card top, PenaltyType penalty, Card.Suit chosenSuit) {
        if (penalty != PenaltyType.NONE) return c.canDefendPenalty(penalty);
        if (c.isQueen()) return true;
        if (chosenSuit != null) return c.getSuit() == chosenSuit || c.getRank() == top.getRank();
        return c.isPlayableOn(top);
    }

    public int calculatePenaltyPoints() {
        int total = 0;
        for (Card c : hand) {
            if (c.getRank() == Card.Rank.NINE) continue;
            total += c.getPoints();
        }
        return total;
    }

    public boolean hasEmptyHand() { return hand.isEmpty(); }
    public int handSize()         { return hand.size(); }

    @Override
    public String toString() { return username + "[" + hand.size() + "]"; }
}