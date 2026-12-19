package com.example.game108.service;

import com.example.game108.bot.BotStrategy;
import com.example.game108.model.Card;
import com.example.game108.model.GameState;
import com.example.game108.model.Player;
import com.example.game108.websocket.SessionManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static com.example.game108.service.TestServices.user;
import static org.junit.jupiter.api.Assertions.*;

/** 3-bosqich: mashq o'yini (botlar bilan, maslahat, hisobga kirmaydi) */
class MashqTest {

    @Test
    void mashq_oyini_darhol_botlar_bilan_boshlanadi_va_royxatda_yoq() {
        GameService service = TestServices.gameService(new ManualScheduler());
        GameState s = service.practiceGame(user(1, "Ali"), 3);
        assertTrue(s.isPractice());
        assertTrue(s.isPrivateTable());
        assertEquals(GameState.Phase.PLAYING, s.getPhase());
        assertEquals(3, s.getPlayers().size());
        assertEquals(2, s.getPlayers().stream().filter(Player::isBot).count());
        assertEquals(GameState.Speed.SLOW, s.getSpeed());
        assertEquals(0, service.listTables(null, null).size());
    }

    @Test
    void oddiy_stolda_maslahat_yoq() {
        GameService service = TestServices.gameService(new ManualScheduler());
        String id = service.createTable(user(1, "Ali"), 2, null, false, null).getGameId();
        service.addBot(id, "u1");
        service.startGame(id, "u1");
        assertThrows(IllegalStateException.class, () -> service.hint(id, "u1"));
    }

    /** Odam faqat maslahatga amal qilib o'ynaydi: har maslahat qoidaga mos bo'lishi shart (aks holda server xato beradi) */
    @RepeatedTest(10)
    void maslahat_doim_qoidaga_mos_va_natija_yozilmaydi() {
        ResultRepository results = Mockito.mock(ResultRepository.class);
        GameService service = new GameService(new SessionManager(new ObjectMapper()), new ManualScheduler(), results, 0, 0, 0);
        AtomicInteger ended = new AtomicInteger();
        service.setGameEndListeners(List.of(st -> ended.incrementAndGet()));

        GameState s = service.practiceGame(user(1, "Ali"), 2 + (int) (Math.random() * 3));
        String id = s.getGameId();
        int steps = 0, hints = 0;
        while (s.getPhase() != GameState.Phase.GAME_END) {
            assertTrue(++steps < 200_000, "O'yin tugamayapti");
            if (s.getPhase() == GameState.Phase.ROUND_END) { service.readyNext(id, "u1"); continue; }
            Player cur = s.getCurrentPlayer();
            if (cur.getId().equals("u1")) {
                Map<String, Object> h = service.hint(id, "u1");
                hints++;
                assertNotNull(h.get("reason"));
                switch ((String) h.get("kind")) {
                    case "PLAY" -> service.playCard(id, "u1",
                            new Card(Card.Suit.valueOf((String) h.get("cardSuit")), Card.Rank.valueOf((String) h.get("cardRank"))),
                            h.get("chosenSuit") == null ? null : Card.Suit.valueOf((String) h.get("chosenSuit")));
                    case "DRAW" -> service.drawCard(id, "u1");
                    case "PASS" -> service.passTurn(id, "u1");
                    default -> fail("Noma'lum maslahat: " + h);
                }
            } else {
                assertThrows(IllegalStateException.class, () -> service.hint(id, "u1"));
                BotStrategy.Move m = BotStrategy.decide(s, cur);
                switch (m.kind()) {
                    case PLAY -> service.playCard(id, cur.getId(), m.card(), m.chosenSuit());
                    case DRAW -> service.drawCard(id, cur.getId());
                    case PASS -> service.passTurn(id, cur.getId());
                }
            }
        }
        assertTrue(hints > 0);
        assertEquals(0, ended.get(), "Mashq o'yini statistikaga kirmasligi kerak");
        Mockito.verify(results, Mockito.never()).save(Mockito.any());
    }
}
