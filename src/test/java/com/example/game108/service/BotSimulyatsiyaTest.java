package com.example.game108.service;

import com.example.game108.bot.BotStrategy;
import com.example.game108.model.GameState;
import com.example.game108.model.Player;
import org.junit.jupiter.api.RepeatedTest;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Bot strategiyasi bilan to'liq o'yinlar: har yurish oddiy (o'yinchi) API orqali beriladi,
 * shuning uchun qoidaga zid yurish bo'lsa server xato qaytaradi va test yiqiladi.
 * Har qadamda: jami kartalar soni 36 ta.
 */
class BotSimulyatsiyaTest {

    @RepeatedTest(25)
    void botlar_oyinni_qoidaga_zid_yurishsiz_oxiriga_yetkazadi() {
        ManualScheduler sch = new ManualScheduler();
        GameService service = TestServices.gameService(sch);
        int players = 2 + (int) (Math.random() * 3);   // 2–4
        String id = service.createTable(TestServices.user(1, "Odam"), players, "FAST", false, null).getGameId();
        for (int i = 1; i < players; i++) service.addBot(id, "u1");
        service.startGame(id, "u1");
        GameState s = service.getGame(id);

        int steps = 0;
        while (s.getPhase() != GameState.Phase.GAME_END) {
            assertTrue(++steps < 200_000, "O'yin tugamayapti");
            if (s.getPhase() == GameState.Phase.ROUND_END) {
                service.readyNext(id, "u1");
                continue;
            }
            assertEquals(36, totalCards(s), "Kartalar yo'qoldi yoki ko'paydi");
            Player cur = s.getCurrentPlayer();
            BotStrategy.Move m = BotStrategy.decide(s, cur);
            switch (m.kind()) {
                case PLAY -> service.playCard(id, cur.getId(), m.card(), m.chosenSuit());
                case DRAW -> service.drawCard(id, cur.getId());
                case PASS -> service.passTurn(id, cur.getId());
            }
        }
        assertTrue(s.getPlayers().stream().anyMatch(p -> p.getTotalScore() >= 108));
        assertTrue(s.getRoundNumber() >= 1);
    }

    private static int totalCards(GameState s) {
        int inHands = s.getPlayers().stream().mapToInt(Player::handSize).sum();
        return inHands + s.getDeck().size() + s.getDiscardPile().size();
    }
}
