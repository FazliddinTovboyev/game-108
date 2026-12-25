package com.example.game108.profil;

import com.example.game108.auth.User;
import com.example.game108.auth.UserRepository;
import com.example.game108.model.GameState;
import com.example.game108.model.Player;
import com.example.game108.service.ResultRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.*;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 2-bosqich: statistika, yutuqlar, tangalar, kunlik sovg'a, reyting, do'stlar */
@SpringBootTest
class ProfilTest {

    @Autowired UserRepository users;
    @Autowired ProfilService profil;
    @Autowired StatistikaYozuvchi yozuvchi;
    @Autowired ResultRepository results;
    @Autowired DostlarService dostlar;
    @Autowired BezakService bezak;

    private GameState oyin(User g, int gScore, User y, int yScore) {
        GameState s = new GameState();
        s.setGameId("T" + System.nanoTime() % 100000);
        s.setRoundNumber(5);
        Player a = new Player(g.playerId(), g.displayName());
        a.setTotalScore(gScore);
        a.setRoundsWon(3);
        a.setSpadesQueenFinishes(1);
        Player b = new Player(y.playerId(), y.displayName());
        b.setTotalScore(yScore);
        b.setResets107(1);
        Player bot = Player.bot("bot-1", "Bot");
        bot.setTotalScore(110);
        s.getPlayers().addAll(List.of(a, b, bot));
        return s;
    }

    @Test
    void oyin_tugashi_statistika_tanga_va_yutuqlar() {
        User g = users.createGuest("Golib");
        User y = users.createGuest("Yutqazgan");
        long coins0 = profil.coins(g.id());
        assertEquals(500, coins0);

        GameState s = oyin(g, -40, y, 60);
        results.save(s);
        yozuvchi.gameEnded(s);

        Statistika sg = profil.stats(g.id());
        assertEquals(1, sg.games());
        assertEquals(1, sg.wins());
        assertEquals(1, sg.onlineGames());
        assertEquals(3, sg.roundsWon());
        assertEquals(1, sg.cleanWins());
        assertEquals(1, sg.bestStreak());
        Statistika sy = profil.stats(y.id());
        assertEquals(1, sy.games());
        assertEquals(0, sy.wins());
        assertEquals(1, sy.resets107());

        // g'olib: 50+25*2=100, yutuqlar: FIRST_GAME 50 + FIRST_WIN 100 + SPADES_QUEEN 200 + CLEAN_WIN 300
        var ug = profil.unlocked(g.id());
        assertTrue(ug.containsAll(List.of("FIRST_GAME", "FIRST_WIN", "SPADES_QUEEN", "CLEAN_WIN")), ug.toString());
        assertEquals(500 + 100 + 50 + 100 + 200 + 300, profil.coins(g.id()));
        // ikkinchi: 10 + FIRST_GAME 50 + RESET_107 200
        assertTrue(profil.unlocked(y.id()).contains("RESET_107"));
        assertEquals(500 + 10 + 50 + 200, profil.coins(y.id()));

        // yutuq ikki marta berilmaydi
        assertTrue(profil.checkAchievements(g.id()).isEmpty());

        // reyting: g'olib yutqazgandan oldin
        Map<String, Object> lb = profil.leaderboard(ProfilService.Davr.ALL, y.id());
        @SuppressWarnings("unchecked") List<Map<String, Object>> top = (List<Map<String, Object>>) lb.get("top");
        int ig = -1, iy = -1;
        for (int i = 0; i < top.size(); i++) {
            if (g.playerId().equals(top.get(i).get("id"))) ig = i;
            if (y.playerId().equals(top.get(i).get("id"))) iy = i;
        }
        assertTrue(ig >= 0 && iy > ig, "g=" + ig + " y=" + iy);
        assertNotNull(lb.get("me"));

        // ketma-ket g'alaba seriyasi va mag'lubiyatda uzilishi
        GameState s2 = oyin(g, 10, y, 50);
        yozuvchi.gameEnded(s2);
        assertEquals(2, profil.stats(g.id()).winStreak());
        GameState s3 = oyin(y, 0, g, 50);
        yozuvchi.gameEnded(s3);
        assertEquals(0, profil.stats(g.id()).winStreak());
        assertEquals(2, profil.stats(g.id()).bestStreak());
    }

    @Test
    void elo_reyting_golibga_qoshiladi_maglubdan_ayriladi() {
        User a = users.createGuest("EloA");
        User b = users.createGuest("EloB");
        assertEquals(1000, profil.stats(a.id()).rating());
        assertEquals(1000, profil.stats(b.id()).rating());

        // a yutadi (kam ball), b yutqazadi; uchinchi — bot (ELO'ga kirmaydi)
        yozuvchi.gameEnded(oyin(a, 0, b, 80));
        int ra = profil.stats(a.id()).rating();
        int rb = profil.stats(b.id()).rating();
        // teng kuchda (1000-1000), K=32, n=2 → g'olib +16, mag'lub −16 (nol yig'indili)
        assertEquals(1016, ra, "g'olib ball oladi");
        assertEquals(984, rb, "mag'lub ball beradi");
        assertEquals(ra - 1000, 1000 - rb, "nol yig'indili: g'olib oqqani = mag'lub bergani");

        // reyting faxriy taxtasi: onlayn o'ynaganlar, a yuqorida
        Map<String, Object> lb = profil.leaderboard(ProfilService.Davr.RATING, a.id());
        @SuppressWarnings("unchecked") List<Map<String, Object>> top = (List<Map<String, Object>>) lb.get("top");
        int ia = -1, ib = -1;
        for (int i = 0; i < top.size(); i++) {
            if (a.playerId().equals(top.get(i).get("id"))) ia = i;
            if (b.playerId().equals(top.get(i).get("id"))) ib = i;
        }
        assertTrue(ia >= 0 && ib > ia, "a=" + ia + " b=" + ib);
        assertEquals(1016, top.get(ia).get("rating"));
    }

    @Test
    void elo_mashq_oyini_reytingga_tasir_qilmaydi() {
        User a = users.createGuest("EloMashq");
        // bitta odam + botlar: online emas, ELO yo'q
        GameState s = new GameState();
        s.setGameId("M" + System.nanoTime() % 100000);
        s.setRoundNumber(3);
        Player me = new Player(a.playerId(), a.displayName());
        me.setTotalScore(0);
        Player bot = Player.bot("bot-1", "Bot");
        bot.setTotalScore(90);
        s.getPlayers().addAll(List.of(me, bot));
        yozuvchi.gameEnded(s);
        assertEquals(1000, profil.stats(a.id()).rating(), "bir odamli o'yin reytingni o'zgartirmaydi");
    }

    @Test
    void tashlab_ketgan_oyinchi_elo_yoqotadi_raqibga_otadi() {
        User a = users.createGuest("TashA");
        User b = users.createGuest("TashB");
        assertEquals(1000, profil.stats(a.id()).rating());
        assertEquals(1000, profil.stats(b.id()).rating());

        // a tashlab ketdi (ro'yxatdan olingan), stolda b qoldi
        GameState s = new GameState();
        s.setGameId("A" + System.nanoTime() % 100000);
        s.getPlayers().add(new Player(b.playerId(), b.displayName()));
        Player aKetdi = new Player(a.playerId(), a.displayName());

        yozuvchi.playerAbandoned(s, aKetdi);

        int ra = profil.stats(a.id()).rating();
        int rb = profil.stats(b.id()).rating();
        assertEquals(984, ra, "tashlab ketgan elo yo'qotadi");
        assertEquals(1016, rb, "qolgan o'yinchiga o'tadi");
        assertEquals(1000 - ra, rb - 1000, "nol yig'indili");
        // tashlab ketganga o'yin + mag'lubiyat yozildi
        Statistika sa = profil.stats(a.id());
        assertEquals(1, sa.games());
        assertEquals(1, sa.onlineGames());
        assertEquals(0, sa.wins());
    }

    @Test
    void tashlab_ketishda_raqib_odam_bolmasa_elo_ozgarmaydi() {
        User a = users.createGuest("TashYolgiz");
        GameState s = new GameState();
        s.setGameId("A" + System.nanoTime() % 100000);
        s.getPlayers().add(Player.bot("bot-1", "Bot"));   // faqat bot qoldi
        yozuvchi.playerAbandoned(s, new Player(a.playerId(), a.displayName()));
        assertEquals(1000, profil.stats(a.id()).rating(), "botga qarshi tashlab ketish reytingga ta'sir qilmaydi");
    }

    @Test
    void eliminatsiya_elo_orin_boyicha_hisoblanadi() {
        User a = users.createGuest("ElimA");
        User b = users.createGuest("ElimB");
        User c = users.createGuest("ElimC");
        // Yakuniy o'rin: a 1-chi (g'olib), b 2-chi, c 3-chi — ballardan QAT'IY NAZAR
        GameState s = new GameState();
        s.setGameId("E" + System.nanoTime() % 100000);
        Player pa = new Player(a.playerId(), a.displayName()); pa.setTotalScore(120); pa.setFinishPlace(1);
        Player pb = new Player(b.playerId(), b.displayName()); pb.setTotalScore(60);  pb.setFinishPlace(2);
        Player pc = new Player(c.playerId(), c.displayName()); pc.setTotalScore(0);   pc.setFinishPlace(3);
        s.getPlayers().addAll(List.of(pa, pb, pc));

        yozuvchi.gameEnded(s);

        int ra = profil.stats(a.id()).rating();
        int rb = profil.stats(b.id()).rating();
        int rc = profil.stats(c.id()).rating();
        assertTrue(ra > rb && rb > rc, "o'rin bo'yicha: " + ra + ">" + rb + ">" + rc);
        assertEquals(0, (ra - 1000) + (rb - 1000) + (rc - 1000), "nol yig'indili");
        // 1-o'rin g'alaba sifatida yoziladi (ko'p ball to'plagan bo'lsa ham)
        assertEquals(1, profil.stats(a.id()).wins());
        assertEquals(0, profil.stats(c.id()).wins());
    }

    @Test
    void kunlik_sovga_seriya_bilan() {
        User u = users.createGuest("Sovgachi");
        Instant d1 = LocalDate.of(2026, 12, 1).atTime(10, 0).atZone(ProfilService.ZONA).toInstant();
        try {
            profil.setClock(Clock.fixed(d1, ProfilService.ZONA));
            assertEquals(true, profil.giftJson(u.id()).get("available"));
            Map<String, Object> r = profil.claimGift(u.id());
            assertEquals(100, r.get("claimed"));
            assertThrows(IllegalStateException.class, () -> profil.claimGift(u.id()));
            assertEquals(false, profil.giftJson(u.id()).get("available"));

            // keyingi 6 kun ketma-ket — 7-kunda eng katta sovg'a va GIFT_7 yutug'i
            for (int day = 2; day <= 7; day++) {
                profil.setClock(Clock.fixed(d1.plus(Duration.ofDays(day - 1)), ProfilService.ZONA));
                r = profil.claimGift(u.id());
                assertEquals(ProfilService.SOVGA[day - 1], r.get("claimed"));
            }
            assertTrue(profil.unlocked(u.id()).contains("GIFT_7"));

            // bir kun o'tkazib yuborilsa — seriya boshidan
            profil.setClock(Clock.fixed(d1.plus(Duration.ofDays(9)), ProfilService.ZONA));
            assertEquals(0, profil.giftStreak(u.id()));
            assertEquals(100, profil.claimGift(u.id()).get("claimed"));
        } finally {
            profil.setClock(Clock.system(ProfilService.ZONA));
        }
    }

    @Test
    void dostlar_qidirish_qoshish_olib_tashlash() {
        User a = users.createGuest("Anvar");
        User b = users.createGuest("Bobur_qidiruv");
        assertTrue(dostlar.search(a.id(), "b").isEmpty(), "1 belgi bilan qidirilmaydi");
        List<Map<String, Object>> f = dostlar.search(a.id(), "bobur_qid");
        assertEquals(1, f.size());
        assertEquals(b.playerId(), f.get(0).get("id"));
        assertEquals(false, f.get(0).get("friend"));
        // % va _ maxsus belgilar sifatida ishlamaydi
        assertTrue(dostlar.search(a.id(), "%%").isEmpty());

        dostlar.add(a.id(), b.id());
        assertEquals(1, dostlar.list(a.id()).size());
        assertEquals(1, dostlar.list(b.id()).size(), "do'stlik ikki tomonlama");
        assertEquals(true, dostlar.search(a.id(), "bobur_qid").get(0).get("friend"));
        assertThrows(IllegalArgumentException.class, () -> dostlar.add(a.id(), a.id()));

        // stolda bo'lmasa chaqirib bo'lmaydi
        assertThrows(IllegalStateException.class, () -> dostlar.invite(a.id(), b.id()));

        dostlar.remove(b.id(), a.id());
        assertTrue(dostlar.list(a.id()).isEmpty());
        assertTrue(dostlar.list(b.id()).isEmpty());
    }

    @Test
    void profil_json_va_yutuqlar_royxati() {
        User u = users.createGuest("Profil");
        Map<String, Object> p = profil.profile(u.id(), true);
        assertEquals("Profil", p.get("name"));
        assertEquals(Yutuq.values().length, ((List<?>) p.get("achievements")).size());
        assertNotNull(p.get("gift"));
        Map<String, Object> other = profil.profile(u.id(), false);
        assertNull(other.get("gift"));
        assertNull(other.get("coins"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void bezaklar_tangaga_olinadi_va_kiyiladi() {
        User u = users.createGuest("Bezakchi");
        Map<String, Object> sh = bezak.shop(u.id());
        assertEquals("BACK_KLASSIK", ((Map<String, String>) sh.get("equipped")).get("back"));
        assertEquals(Bezak.values().length, ((List<?>) sh.get("items")).size());

        // 500 tanga: Atlas (800) ga yetmaydi
        assertThrows(IllegalStateException.class, () -> bezak.buy(u.id(), "BACK_ATLAS"));
        assertEquals(500, profil.coins(u.id()));
        // yutuq bilan ochiladigani sotilmaydi
        assertThrows(IllegalStateException.class, () -> bezak.buy(u.id(), "BACK_CHEMPION"));
        assertThrows(IllegalStateException.class, () -> bezak.use(u.id(), "BACK_CHEMPION"));
        // olinmaganini kiyib bo'lmaydi
        assertThrows(IllegalStateException.class, () -> bezak.use(u.id(), "TABLE_KOK"));
        assertThrows(IllegalArgumentException.class, () -> bezak.buy(u.id(), "YOQ"));

        profil.addCoins(u.id(), 300);                       // 800
        sh = bezak.buy(u.id(), "TABLE_KOK");
        assertEquals(200, profil.coins(u.id()));
        assertEquals("TABLE_KOK", ((Map<String, String>) sh.get("equipped")).get("table"), "olingani darhol kiyiladi");
        assertThrows(IllegalStateException.class, () -> bezak.buy(u.id(), "TABLE_KOK"));
        assertEquals(200, profil.coins(u.id()), "qayta olishda tanga yechilmaydi");

        bezak.use(u.id(), "TABLE_YASHIL");
        assertEquals("TABLE_YASHIL", bezak.equipped(u.id()).get("table"));
        bezak.use(u.id(), "TABLE_KOK");
        assertEquals("TABLE_KOK", bezak.equipped(u.id()).get("table"));
    }
}
