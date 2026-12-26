package com.example.game108.profil;

import com.example.game108.model.GameState;
import com.example.game108.model.Player;
import com.example.game108.service.GameEndListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * O'yin tugaganda har bir odam o'yinchining statistikasini yangilaydi,
 * virtual tanga beradi va yangi yutuqlarni tekshiradi.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StatistikaYozuvchi implements GameEndListener {

    /** G'olibga: 50 + har raqib uchun 25; qolganlarga ishtirok uchun 10 (faqat virtual) */
    static int coinsFor(boolean win, int players) {
        return win ? 50 + 25 * Math.max(1, players - 1) : 10;
    }

    private final JdbcTemplate jdbc;
    private final ProfilService profil;

    @Override
    public void gameEnded(GameState state) {
        // Yakuniy o'rin belgilangan bo'lsa (eliminatsiya o'yini) — shu bo'yicha, aks holda ball bo'yicha
        List<Player> sorted = state.getPlayers().stream()
                .sorted(Comparator.comparingInt((Player p) ->
                        p.getFinishPlace() > 0 ? p.getFinishPlace() : p.getTotalScore())).toList();
        long humans = sorted.stream().filter(p -> !p.isBot()).count();
        // ELO reyting o'zgarishi — faqat 2+ odam o'rtasida (bot va 1 odamli o'yin ta'sir qilmaydi)
        Map<Long, Integer> eloDelta = humans >= 2 ? hisoblaElo(sorted) : Map.of();
        for (int i = 0; i < sorted.size(); i++) {
            Player p = sorted.get(i);
            Long uid = userId(p);
            if (uid == null) continue;
            boolean win = i == 0;
            try {
                profil.ensureStatsRow(uid);
                jdbc.update("""
                        UPDATE user_stats SET
                            games = games + 1,
                            wins = wins + ?,
                            online_games = online_games + ?,
                            rounds_won = rounds_won + ?,
                            queen_finishes = queen_finishes + ?,
                            spades_queen_finishes = spades_queen_finishes + ?,
                            resets_107 = resets_107 + ?,
                            spades_kings = spades_kings + ?,
                            clean_wins = clean_wins + ?,
                            win_streak = CASE WHEN ? THEN win_streak + 1 ELSE 0 END,
                            best_streak = CASE WHEN ? AND win_streak + 1 > best_streak THEN win_streak + 1 ELSE best_streak END
                        WHERE user_id = ?""",
                        win ? 1 : 0, humans >= 2 ? 1 : 0, p.getRoundsWon(), p.getQueenFinishes(),
                        p.getSpadesQueenFinishes(), p.getResets107(), p.getSpadesKings(),
                        win && p.getTotalScore() <= 0 ? 1 : 0, win, win, uid);
                Integer d = eloDelta.get(uid);
                if (d != null && d != 0)
                    jdbc.update("UPDATE user_stats SET rating = GREATEST(100, rating + ?) WHERE user_id = ?", d, uid);
                int earned = coinsFor(win, sorted.size());
                profil.addCoins(uid, earned);
                profil.notifyCoins(uid, earned, win ? "G'alaba uchun" : "O'yin uchun");
                profil.checkAchievements(uid);
            } catch (Exception e) {
                log.warn("Statistikani yozib bo'lmadi (u{}): {}", uid, e.getMessage());
            }
        }
    }

    /**
     * O'yinchi o'yinni tashlab ketdi (3 marta yurmay chiqarildi) — mag'lub sanaladi:
     * elosi stolda qolgan har bir odam o'yinchiga (juftlab, nol-yig'indili) o'tadi,
     * o'yin soni + 1, g'alaba ketma-ketligi nolga. Qarshisida odam bo'lmasa — hech nima.
     */
    @Override
    public void playerAbandoned(GameState state, Player kicked) {
        Long qid = userId(kicked);
        if (qid == null) return;   // bot yoki noto'g'ri id

        List<Player> qolgan = state.getPlayers().stream()
                .filter(p -> !p.isBot() && userId(p) != null).toList();
        if (qolgan.isEmpty()) return;   // qarshisida odam yo'q — reyting o'zgarmaydi

        try {
            profil.ensureStatsRow(qid);
            Integer rq = jdbc.queryForObject("SELECT rating FROM user_stats WHERE user_id = ?", Integer.class, qid);
            int reytingQ = rq == null ? 1000 : rq;

            final int K = 32;
            int n = qolgan.size() + 1;   // qolganlar + tashlab ketgan
            int jamiDelta = 0;
            for (Player r : qolgan) {
                Long rid = userId(r);
                profil.ensureStatsRow(rid);
                Integer rr = jdbc.queryForObject("SELECT rating FROM user_stats WHERE user_id = ?", Integer.class, rid);
                int reytingR = rr == null ? 1000 : rr;
                double kutilgan = 1.0 / (1.0 + Math.pow(10, (reytingR - reytingQ) / 400.0));
                int dQ = (int) Math.round(K * (0.0 - kutilgan) / (n - 1));   // tashlab ketgan yutqazdi (manfiy)
                jamiDelta += dQ;
                if (dQ != 0)   // raqib shuncha oladi (nol-yig'indi); bu ham onlayn o'yin — leaderboard'ga tushsin
                    jdbc.update("UPDATE user_stats SET rating = GREATEST(100, rating + ?), online_games = GREATEST(online_games, 1) WHERE user_id = ?", -dQ, rid);
            }
            jdbc.update("""
                    UPDATE user_stats SET
                        rating = GREATEST(100, rating + ?),
                        games = games + 1,
                        online_games = online_games + 1,
                        win_streak = 0
                    WHERE user_id = ?""", jamiDelta, qid);
            log.info("Tashlab ketgan o'yinchi u{} elo {} ({} raqib)", qid, jamiDelta, qolgan.size());
        } catch (Exception e) {
            log.warn("Tashlab ketish elosi yozilmadi (u{}): {}", qid, e.getMessage());
        }
    }

    /**
     * Ko'p o'yinchili ELO: har bir odam qolgan har bir odamga qarshi juftlab taqqoslanadi
     * (kam ball = yaxshi joy). Yutgan ball oladi, yutqazgan shuncha beradi (nol yig'indili).
     * @return uid → reyting o'zgarishi (musbat yoki manfiy)
     */
    private Map<Long, Integer> hisoblaElo(List<Player> sorted) {
        // ball = taqqoslash qiymati: yakuniy o'rin (kichik = yaxshi) yoki ball (kam = yaxshi)
        record Odam(long uid, int ball, int reyting) {}
        List<Odam> h = new ArrayList<>();
        for (Player p : sorted) {
            Long uid = userId(p);
            if (uid == null) continue;
            profil.ensureStatsRow(uid);
            Integer r = jdbc.queryForObject("SELECT rating FROM user_stats WHERE user_id = ?", Integer.class, uid);
            int taqqos = p.getFinishPlace() > 0 ? p.getFinishPlace() : p.getTotalScore();
            h.add(new Odam(uid, taqqos, r == null ? 1000 : r));
        }
        if (h.size() < 2) return Map.of();
        final int K = 32, n = h.size();
        Map<Long, Integer> delta = new HashMap<>();
        for (Odam a : h) {
            double kutilgan = 0, haqiqiy = 0;
            for (Odam b : h) {
                if (a == b) continue;
                kutilgan += 1.0 / (1.0 + Math.pow(10, (b.reyting() - a.reyting()) / 400.0));
                haqiqiy += a.ball() < b.ball() ? 1.0 : a.ball() > b.ball() ? 0.0 : 0.5;
            }
            delta.put(a.uid(), (int) Math.round(K * (haqiqiy - kutilgan) / (n - 1)));
        }
        return delta;
    }

    static Long userId(Player p) {
        if (p.isBot() || p.getId() == null || !p.getId().startsWith("u")) return null;
        try { return Long.parseLong(p.getId().substring(1)); } catch (NumberFormatException e) { return null; }
    }
}
