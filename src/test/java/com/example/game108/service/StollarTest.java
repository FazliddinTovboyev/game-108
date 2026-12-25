package com.example.game108.service;

import com.example.game108.model.GameState;
import com.example.game108.model.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.example.game108.service.TestServices.user;
import static org.junit.jupiter.api.Assertions.*;

class StollarTest {

    private ManualScheduler sch;
    private GameService service;

    @BeforeEach
    void tayyorla() {
        sch = new ManualScheduler();
        service = TestServices.gameService(sch);
    }

    @Test
    void tez_oyin_ikki_odamni_bir_stolga_otqazadi_va_tolsa_boshlaydi() {
        GameState a = service.quickGame(user(1, "Ali"), 2);
        GameState b = service.quickGame(user(2, "Vali"), 2);
        assertSame(a, b);
        assertEquals(GameState.Phase.PLAYING, a.getPhase());
    }

    @Test
    void tez_oyin_boshqa_hajmdagi_stolga_qoshmaydi() {
        GameState a = service.quickGame(user(1, "Ali"), 2);
        GameState b = service.quickGame(user(2, "Vali"), 3);
        assertNotSame(a, b);
    }

    @Test
    void tez_oyin_vaqt_tugasa_botlar_bilan_toldiriladi() {
        GameState s = service.quickGame(user(1, "Ali"), null);
        assertEquals(GameState.Phase.WAITING, s.getPhase());
        sch.runPending();   // quickFill
        assertEquals(GameState.Phase.PLAYING, s.getPhase());
        assertEquals(4, s.getPlayers().size());
        assertEquals(3, s.getPlayers().stream().filter(Player::isBot).count());
    }

    @Test
    void ochiq_stol_royxatda_yopiq_stol_royxatda_yoq() {
        service.createTable(user(1, "Ali"), 3, "FAST", false, null);
        service.createTable(user(2, "Vali"), 2, "SLOW", true, "sir");
        assertEquals(1, service.listTables(null, null).size());
        assertEquals(1, service.listTables(3, "FAST").size());
        assertEquals(0, service.listTables(2, null).size());
    }

    @Test
    void parolli_stol_parol_yoki_taklif_bilan() {
        GameState s = service.createTable(user(1, "Ali"), 4, "NORMAL", false, "sir123");
        assertTrue(s.isPrivateTable());
        String id = s.getGameId();

        IllegalArgumentException e1 = assertThrows(IllegalArgumentException.class,
                () -> service.joinTable(user(2, "Vali"), id, null, null));
        assertEquals("PASSWORD_REQUIRED", e1.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> service.joinTable(user(2, "Vali"), id, "xato", null));

        service.joinTable(user(2, "Vali"), id, "sir123", null);
        service.joinTable(user(3, "Soli"), id, null, s.getInviteKey());
        assertEquals(3, s.getPlayers().size());
    }

    @Test
    void faqat_egasi_boshlaydi_va_bot_qoshadi() {
        String id = service.createTable(user(1, "Ali"), 3, null, false, null).getGameId();
        service.joinTable(user(2, "Vali"), id, null, null);
        assertThrows(IllegalStateException.class, () -> service.startGame(id, "u2"));
        assertThrows(IllegalStateException.class, () -> service.addBot(id, "u2"));
        service.addBot(id, "u1");
        service.startGame(id, "u1");
        assertEquals(GameState.Phase.PLAYING, service.getGame(id).getPhase());
        // boshlangan stolga yangi odam kira olmaydi
        assertThrows(IllegalStateException.class, () -> service.joinTable(user(3, "Soli"), id, null, null));
    }

    @Test
    void egasi_chiqsa_egalik_keyingi_odamga_otadi_hamma_chiqsa_stol_yopiladi() {
        String id = service.createTable(user(1, "Ali"), 3, null, false, null).getGameId();
        service.joinTable(user(2, "Vali"), id, null, null);
        service.leaveTable("u1");
        assertEquals("u2", service.getGame(id).getOwnerId());
        service.leaveTable("u2");
        assertThrows(IllegalArgumentException.class, () -> service.getGame(id));
    }

    @Test
    void vaqt_tugasa_navbat_avtomatik_otadi_va_ikki_martadan_keyin_kompyuter_oynaydi() {
        String id = service.createTable(user(1, "Ali"), 2, "FAST", false, null).getGameId();
        service.joinTable(user(2, "Vali"), id, null, null);
        service.startGame(id, "u1");
        GameState s = service.getGame(id);
        Player first = s.getCurrentPlayer();

        int guard = 0;
        while (s.getCurrentPlayer() == first && s.getPhase() == GameState.Phase.PLAYING && guard++ < 20) {
            sch.runPending();
        }
        assertTrue(s.getCurrentPlayer() != first || s.getPhase() != GameState.Phase.PLAYING,
                "Vaqt tugagach navbat o'tishi kerak edi");
        assertEquals(1, first.getMissedTurns());
    }

    @Test
    void uzilgan_oyinchi_qaytsa_holati_tiklanadi() {
        String id = service.createTable(user(1, "Ali"), 2, null, false, null).getGameId();
        service.joinTable(user(2, "Vali"), id, null, null);
        service.startGame(id, "u1");
        GameState s = service.getGame(id);

        service.onDisconnect("u2");
        assertFalse(s.findPlayer("u2").isConnected());
        assertTrue(s.findPlayer("u2").isAutoPlayed());

        service.onConnect(user(2, "Vali"));
        assertTrue(s.findPlayer("u2").isConnected());
        assertEquals(id, service.tableOf("u2"));
    }

    @Test
    void uch_marta_yurmagan_oyinchi_chiqariladi_oyin_davom_etadi_kartalar_dekaga_qaytadi() {
        String id = service.createTable(user(1, "Ali"), 3, "FAST", false, null).getGameId();
        service.joinTable(user(2, "Vali"), id, null, null);
        service.joinTable(user(3, "Soli"), id, null, null);
        service.startGame(id, "u1");
        GameState s = service.getGame(id);

        int kartalarBoshida = jamiKartalar(s);
        Player birinchi = s.getCurrentPlayer();

        // hech kim yurmaydi — taymerlarni ishga tushiraveramiz; 3 marta yurmagan chiqadi
        int guard = 0;
        while (s.getPlayers().size() == 3 && s.getPhase() == GameState.Phase.PLAYING && guard++ < 200)
            sch.runPending();

        assertEquals(2, s.getPlayers().size(), "bitta o'yinchi chiqarilishi kerak edi");
        assertNull(s.findPlayer(birinchi.getId()), "birinchi o'yinchi stolda bo'lmasligi kerak");
        assertEquals(GameState.Phase.PLAYING, s.getPhase(), "qolgan 2 o'yinchi bilan o'yin davom etishi kerak");
        assertEquals(GameService.MAX_MISSED_TURNS, birinchi.getMissedTurns());
        assertTrue(birinchi.getHand().isEmpty(), "chiqarilgan o'yinchi qo'li bo'sh bo'lishi kerak");
        assertEquals(kartalarBoshida, jamiKartalar(s), "kartalar yo'qolmasligi — dekaga qaytishi kerak");
    }

    @Test
    void ikki_kishilik_stolda_biri_chiqarilsa_oyin_yakunlanadi() {
        String id = service.createTable(user(1, "Ali"), 2, "FAST", false, null).getGameId();
        service.joinTable(user(2, "Vali"), id, null, null);
        service.startGame(id, "u1");
        GameState s = service.getGame(id);
        Player birinchi = s.getCurrentPlayer();

        int guard = 0;
        while (s.getPhase() == GameState.Phase.PLAYING && guard++ < 200)
            sch.runPending();

        assertEquals(GameState.Phase.GAME_END, s.getPhase());
        assertEquals(1, s.getPlayers().size());
        assertNull(s.findPlayer(birinchi.getId()));
    }

    @Test
    void navbat_chiqqan_oyinchini_otkazib_yuboradi() {
        GameState s = new GameState();
        Player a = new Player("u1", "A"), b = new Player("u2", "B"), c = new Player("u3", "C");
        s.getPlayers().addAll(java.util.List.of(a, b, c));
        s.setCurrentPlayerIndex(0);
        b.setEliminated(true);
        s.nextTurn();                       // 0(A) → 2(C), chunki 1(B) chiqqan
        assertSame(c, s.getCurrentPlayer());
        assertEquals(2, s.activeCount());
    }

    /** Dekadagi + stoldagi + barcha qo'llardagi kartalar soni (yo'qolmaganini tekshirish uchun) */
    private static int jamiKartalar(GameState s) {
        int h = s.getPlayers().stream().mapToInt(Player::handSize).sum();
        return s.getDeck().size() + s.getDiscardPile().size() + h;
    }

    @Test
    void oyin_tugagach_yangi_oyin_ballarni_nolga_qaytaradi() {
        String id = service.createTable(user(1, "Ali"), 2, null, false, null).getGameId();
        service.addBot(id, "u1");
        service.startGame(id, "u1");
        GameState s = service.getGame(id);
        // o'yinni tugatib qo'yamiz
        s.setPhase(GameState.Phase.GAME_END);
        s.getPlayers().forEach(p -> p.setTotalScore(110));
        service.newGame(id, "u1");
        assertEquals(GameState.Phase.WAITING, s.getPhase());
        assertTrue(s.getPlayers().stream().allMatch(p -> p.getTotalScore() == 0));
        assertEquals(0, s.getRoundNumber());
    }
}
