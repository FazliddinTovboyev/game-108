package com.example.game108.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class Card {

    public enum Suit {
        SPADES("♠"), HEARTS("♥"), DIAMONDS("♦"), CLUBS("♣");
        private final String symbol;
        Suit(String s) { this.symbol = s; }
        public String getSymbol() { return symbol; }
    }

    public enum Rank {
        SIX(6, "6"),
        SEVEN(7, "7"),
        EIGHT(8, "8"),
        NINE(9, "9"),
        TEN(10, "10"),
        JACK(2, "J"),
        QUEEN(3, "Q"),
        KING(4, "K"),
        ACE(11, "A");

        private final int points;
        private final String label;
        Rank(int p, String l) { this.points = p; this.label = l; }
        public int getPoints() { return points; }
        public String getLabel() { return label; }
    }

    private Suit suit;
    private Rank rank;

    public boolean isSix()         { return rank == Rank.SIX; }
    public boolean isSeven()       { return rank == Rank.SEVEN; }
    public boolean isEight()       { return rank == Rank.EIGHT; }
    public boolean isQueen()       { return rank == Rank.QUEEN; }
    public boolean isKing()        { return rank == Rank.KING; }
    public boolean isAce()         { return rank == Rank.ACE; }
    public boolean isSpadesKing()  { return rank == Rank.KING  && suit == Suit.SPADES; }
    public boolean isSpadesQueen() { return rank == Rank.QUEEN && suit == Suit.SPADES; }

    public int getPoints() { return rank.getPoints(); }

    /** Bu karta topCard ustiga yurilishi mumkinmi (oddiy qoida) */
    public boolean isPlayableOn(Card top) {
        if (this.isQueen()) return true;
        return this.suit == top.getSuit() || this.rank == top.getRank();
    }

    /** Penalty holatida javob berish mumkinmi */
    public boolean canDefendPenalty(PenaltyType type) {
        return switch (type) {
            case SIX         -> this.isSix();
            case SEVEN       -> this.isSeven();
            case SPADES_KING -> this.isSpadesKing();
            default          -> false;
        };
    }

    public String toDisplay() {
        return rank.getLabel() + suit.getSymbol();
    }

    @Override
    public String toString() { return toDisplay(); }
}