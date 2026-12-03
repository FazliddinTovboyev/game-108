package com.example.game108.service;

import com.example.game108.model.Card;
import com.example.game108.model.GameState;
import com.example.game108.model.PenaltyType;
import com.example.game108.model.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Karta olish / "Yo'q" qoidasi: navbatda 1 ta karta, pass faqat karta olgandan keyin. */
class KartaOlishQoidasiTest {

    private String XONA;

    private GameService service;
    private GameState state;

    @BeforeEach
    void tayyorla() {
        service = TestServices.gameService(new ManualScheduler());
        XONA = service.createTable(TestServices.user(1, "ali"), 2, "NORMAL", false, null).getGameId();
        service.joinTable(TestServices.user(2, "vali"), XONA, null, null);
        service.startGame(XONA, "u1");
        state = service.getGame(XONA);

        // Tasodifiy tarqatishni nazorat ostiga olamiz
        state.clearPenalty();
        state.clearQueenState();
        state.setTurnTo(0);
        state.placeCard(new Card(Card.Suit.HEARTS, Card.Rank.TEN));
        state.getPlayers().get(0).setHand(new ArrayList<>(List.of(
                new Card(Card.Suit.HEARTS, Card.Rank.NINE),
                new Card(Card.Suit.HEARTS, Card.Rank.EIGHT),
                new Card(Card.Suit.CLUBS, Card.Rank.JACK))));
        state.getPlayers().get(1).setHand(new ArrayList<>(List.of(
                new Card(Card.Suit.CLUBS, Card.Rank.NINE),
                new Card(Card.Suit.CLUBS, Card.Rank.TEN))));
    }

    private Player joriy() { return state.getCurrentPlayer(); }

    @Test
    void karta_olmasdan_pass_qilib_bolmaydi() {
        assertThrows(IllegalStateException.class, () -> service.passTurn(XONA, "u1"));
        assertEquals("u1", joriy().getId());
    }

    @Test
    void navbatda_faqat_bitta_karta_olinadi() {
        int oldin = joriy().handSize();
        service.drawCard(XONA, "u1");
        assertEquals(oldin + 1, joriy().handSize());
        assertThrows(IllegalStateException.class, () -> service.drawCard(XONA, "u1"));
        assertEquals(oldin + 1, state.findPlayer("u1").handSize());
    }

    @Test
    void karta_olgandan_keyin_pass_mumkin_va_navbat_otadi() {
        service.drawCard(XONA, "u1");
        service.passTurn(XONA, "u1");
        assertEquals("u2", joriy().getId());
        assertFalse(state.isCurrentPlayerDrew());
        // Keyingi o'yinchi ham karta olmasdan pass qila olmaydi
        assertThrows(IllegalStateException.class, () -> service.passTurn(XONA, "u2"));
    }

    @Test
    void karta_olgandan_keyin_yurish_mumkin() {
        service.drawCard(XONA, "u1");
        service.playCard(XONA, "u1", new Card(Card.Suit.HEARTS, Card.Rank.NINE), null);
        assertEquals("u2", joriy().getId());
        assertFalse(state.isCurrentPlayerDrew());
    }

    @Test
    void sakkizdan_keyin_yana_bitta_karta_olish_mumkin() {
        service.drawCard(XONA, "u1");
        service.playCard(XONA, "u1", new Card(Card.Suit.HEARTS, Card.Rank.EIGHT), null);
        assertEquals("u1", joriy().getId(), "8 dan keyin navbat qoladi");
        assertFalse(state.isCurrentPlayerDrew());
        assertThrows(IllegalStateException.class, () -> service.passTurn(XONA, "u1"));
        service.drawCard(XONA, "u1");
        service.passTurn(XONA, "u1");
        assertEquals("u2", joriy().getId());
    }

    @Test
    void jarimada_pass_qilib_bolmaydi_karta_olish_jarimani_beradi() {
        state.setPenaltyType(PenaltyType.SEVEN);
        state.setPenaltyCount(2);
        assertThrows(IllegalStateException.class, () -> service.passTurn(XONA, "u1"));

        int oldin = joriy().handSize();
        service.drawCard(XONA, "u1");
        assertEquals(oldin + 2, state.findPlayer("u1").handSize());
        assertEquals("u2", joriy().getId());
        assertFalse(state.isPenaltyActive());
        assertFalse(state.isCurrentPlayerDrew());
    }
}
