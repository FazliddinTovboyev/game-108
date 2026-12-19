package com.example.game108.bot;

import com.example.game108.model.Card;
import com.example.game108.model.GameState;
import com.example.game108.model.Player;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Kompyuter o'yinchisi: bitta qadamni tanlaydi (qoidalarni o'zgartirmaydi,
 * faqat GameService qabul qiladigan yurishlardan birini tanlaydi).
 *
 * Strategiya (oddiy, lekin mantiqli):
 *  - jarima bo'lsa: javob kartasi bo'lsa yuradi, bo'lmasa jarimani oladi;
 *  - aks holda ochko'p kartadan qutuladi (A, 10, 9 ...), damani oxiriga saqlaydi;
 *    oxirgi kartasi 8 bo'lib qolmasligiga harakat qiladi;
 *  - mos karta bo'lmasa — bitta karta oladi, keyin ham bo'lmasa — "Yo'q".
 */
public final class BotStrategy {

    public enum Kind { PLAY, DRAW, PASS }

    public record Move(Kind kind, Card card, Card.Suit chosenSuit) {
        static Move play(Card c, Card.Suit s) { return new Move(Kind.PLAY, c, s); }
        static Move draw() { return new Move(Kind.DRAW, null, null); }
        static Move pass() { return new Move(Kind.PASS, null, null); }
    }

    private BotStrategy() {}

    public static Move decide(GameState state, Player me) {
        Card.Suit chosen = state.isQueenActive() ? state.getChosenSuit() : null;
        List<Card> playable = me.getHand().stream()
                .filter(c -> Player.isCardPlayable(c, state.getTopCard(), state.getPenaltyType(), chosen))
                .toList();

        if (state.isPenaltyActive()) {
            return playable.isEmpty() ? Move.draw() : Move.play(playable.get(0), null);
        }

        Optional<Card> best = playable.stream()
                .filter(c -> !(c.isQueen() && me.handSize() > 1 && playable.size() > 1)) // damani saqlaymiz
                .filter(c -> !(c.isEight() && me.handSize() == 1))                      // 8 bilan tugatib bo'lmaydi
                .max(Comparator.comparingInt((Card c) -> score(c, me)));
        if (best.isEmpty() && !playable.isEmpty()) best = Optional.of(playable.get(0));

        if (best.isPresent()) {
            Card c = best.get();
            return Move.play(c, c.isQueen() ? favouriteSuit(me, c) : null);
        }
        return state.isCurrentPlayerDrew() ? Move.pass() : Move.draw();
    }

    /**
     * Mashq o'yinidagi maslahat uchun: nega aynan shu yurish (mijoz tarjima qiladigan kod).
     */
    public static String reason(GameState state, Player me, Move m) {
        switch (m.kind()) {
            case PASS: return "PASS";
            case DRAW: return state.isPenaltyActive() ? "PENALTY_TAKE" : "DRAW";
            default: break;
        }
        Card c = m.card();
        if (state.isPenaltyActive()) return "PENALTY_ANSWER";
        if (c.isQueen()) return me.handSize() == 1 ? "QUEEN_FINISH" : "QUEEN_ONLY";
        if (me.handSize() == 1) return "LAST_CARD";
        if (c.isEight()) return "EIGHT_AGAIN";
        if (c.isSix() || c.isSeven() || c.isSpadesKing()) return "PENALTY_GIVE";
        if (c.isAce()) return "ACE_SKIP";
        if (c.getPoints() >= 10) return "HEAVY";
        return "MATCH";
    }

    /** Yurish uchun karta qanchalik "yaxshi" */
    private static int score(Card c, Player me) {
        int s = c.getPoints() * 2;                  // og'ir kartadan qutulish
        if (c.isSix() || c.isSeven() || c.isSpadesKing()) s += 6; // raqibga jarima
        if (c.isAce()) s += 4;                      // navbat o'tkazish
        if (c.isEight() && me.handSize() > 2) s += 8; // 8 — yana yurish imkoni
        if (c.getRank() == Card.Rank.NINE) s -= 6;  // 9 ballga qo'shilmaydi — saqlasa bo'ladi
        if (c.isQueen()) s -= 30;                   // damani oxiriga (minus ball beradi)
        return s;
    }

    /** Damadan keyin qo'lda eng ko'p bo'lgan mast (damaning o'zini hisobga olmay) */
    static Card.Suit favouriteSuit(Player me, Card queen) {
        Map<Card.Suit, Integer> cnt = new EnumMap<>(Card.Suit.class);
        for (Card c : me.getHand()) {
            if (c == queen || (c.getSuit() == queen.getSuit() && c.getRank() == queen.getRank())) continue;
            cnt.merge(c.getSuit(), 1, Integer::sum);
        }
        return cnt.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(queen.getSuit());
    }
}
