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

    public Player(String id, String username) {
        this.id = id;
        this.username = username;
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