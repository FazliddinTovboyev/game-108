package com.example.game108.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Deck {

    private final List<Card> cards = new ArrayList<>();

    public Deck() { reset(); }

    public void reset() {
        cards.clear();
        for (Card.Suit suit : Card.Suit.values())
            for (Card.Rank rank : Card.Rank.values())
                cards.add(new Card(suit, rank));
        Collections.shuffle(cards);
    }

    public Card draw() {
        if (cards.isEmpty()) throw new IllegalStateException("Deka bo'sh!");
        return cards.remove(cards.size() - 1);
    }

    public List<Card> draw(int count) {
        List<Card> drawn = new ArrayList<>();
        for (int i = 0; i < count && !cards.isEmpty(); i++)
            drawn.add(draw());
        return drawn;
    }

    public void refillFrom(List<Card> discarded) {
        cards.addAll(discarded);
        Collections.shuffle(cards);
    }

    public boolean isEmpty() { return cards.isEmpty(); }
    public int size()        { return cards.size(); }
}