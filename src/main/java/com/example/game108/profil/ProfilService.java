package com.example.game108.profil;

import com.example.game108.dto.GameMessage;
import com.example.game108.websocket.SessionManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * Profil: statistika, yutuqlar, kunlik sovg'a, reyting.
 * Tangalar faqat virtual — sotib olinmaydi va hech narsaga almashtirilmaydi.
 */
@Slf4j
@Service
public class ProfilService {

    public static final ZoneId ZONA = ZoneId.of("Asia/Tashkent");
    /** Kunlik sovg'a: seriyaning 1..7-kuni */
    public static final int[] SOVGA = {100, 150, 200, 250, 300, 400, 600};

    private final JdbcTemplate jdbc;
    private final SessionManager sessions;
    private Clock clock = Clock.system(ZONA);

    @Autowired
    public ProfilService(JdbcTemplate jdbc, SessionManager sessions) {
        this.jdbc = jdbc;
        this.sessions = sessions;
    }

    /** Testlar uchun: vaqtni boshqarish */
    void setClock(Clock c) { this.clock = c; }

    // ══ statistika ══

    public Statistika stats(long uid) {
        int friends = count("SELECT COUNT(*) FROM friends WHERE user_id = ?", uid);
        int gift = giftStreak(uid);
        List<Statistika> l = jdbc.query("SELECT * FROM user_stats WHERE user_id = ?", (rs, i) -> new Statistika(
                rs.getInt("games"), rs.getInt("wins"), rs.getInt("online_games"), rs.getInt("rounds_won"),
                rs.getInt("queen_finishes"), rs.getInt("spades_queen_finishes"), rs.getInt("resets_107"),
                rs.getInt("spades_kings"), rs.getInt("clean_wins"), rs.getInt("win_streak"),
                rs.getInt("best_streak"), friends, gift, rs.getInt("rating")), uid);
        return l.isEmpty() ? Statistika.empty(friends, gift) : l.get(0);
    }

    void ensureStatsRow(long uid) {
        jdbc.update("INSERT INTO user_stats (user_id) SELECT ? WHERE NOT EXISTS (SELECT 1 FROM user_stats WHERE user_id = ?)",
                uid, uid);
    }

    public long coins(long uid) {
        Long c = jdbc.queryForObject("SELECT coins FROM users WHERE id = ?", Long.class, uid);
        return c == null ? 0 : c;
    }

    public void addCoins(long uid, long amount) {
        if (amount != 0) jdbc.update("UPDATE users SET coins = coins + ? WHERE id = ?", amount, uid);
    }

    /** O'yinchiga "+N tanga" xabari (ulangan bo'lsa) */
    public void notifyCoins(long uid, long earned, String reason) {
        sessions.sendToPlayer("u" + uid, GameMessage.of("COINS", null, Map.of(
                "earned", earned, "coins", coins(uid), "reason", reason)));
    }

    // ══ yutuqlar ══

    public Set<String> unlocked(long uid) {
        return new HashSet<>(jdbc.queryForList("SELECT code FROM user_achievements WHERE user_id = ?", String.class, uid));
    }

    /**
     * Yangi ochilgan yutuqlarni yozadi, mukofot tangalarini qo'shadi va o'yinchiga xabar yuboradi.
     * @return yangi ochilganlar
     */
    public List<Yutuq> checkAchievements(long uid) {
        Statistika s = stats(uid);
        Set<String> have = unlocked(uid);
        List<Yutuq> fresh = new ArrayList<>();
        for (Yutuq y : Yutuq.values()) {
            if (have.contains(y.name()) || !y.reached(s)) continue;
            int n = jdbc.update("INSERT INTO user_achievements (user_id, code) SELECT ?, ? WHERE NOT EXISTS " +
                    "(SELECT 1 FROM user_achievements WHERE user_id = ? AND code = ?)", uid, y.name(), uid, y.name());
            if (n == 0) continue;
            addCoins(uid, y.reward);
            fresh.add(y);
        }
        for (Yutuq y : fresh) {
            sessions.sendToPlayer("u" + uid, GameMessage.of("ACHIEVEMENT", null, Map.of(
                    "code", y.name(), "emoji", y.emoji, "title", y.title, "reward", y.reward,
                    "coins", coins(uid))));
        }
        return fresh;
    }

    public List<Map<String, Object>> achievementsJson(long uid, Statistika s) {
        Map<String, Instant> at = new HashMap<>();
        jdbc.query("SELECT code, unlocked_at FROM user_achievements WHERE user_id = ?", rs -> {
            Timestamp t = rs.getTimestamp("unlocked_at");
            at.put(rs.getString("code"), t == null ? null : t.toInstant());
        }, uid);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Yutuq y : Yutuq.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", y.name());
            m.put("emoji", y.emoji);
            m.put("title", y.title);
            m.put("desc", y.desc);
            m.put("target", y.target);
            m.put("progress", y.progress(s));
            m.put("reward", y.reward);
            m.put("unlocked", at.containsKey(y.name()));
            if (at.get(y.name()) != null) m.put("unlockedAt", at.get(y.name()).toEpochMilli());
            out.add(m);
        }
        return out;
    }

    // ══ kunlik sovg'a ══

    private LocalDate today() { return LocalDate.now(clock.withZone(ZONA)); }

    /** Hozirgi seriya (kecha yoki bugun olingan bo'lsa saqlanadi, aks holda 0) */
    public int giftStreak(long uid) {
        Map<String, Object> r = giftRow(uid);
        if (r == null) return 0;
        LocalDate last = (LocalDate) r.get("date");
        int streak = (int) r.get("streak");
        if (last == null) return 0;
        LocalDate t = today();
        return (last.equals(t) || last.equals(t.minusDays(1))) ? streak : 0;
    }

    private Map<String, Object> giftRow(long uid) {
        List<Map<String, Object>> l = jdbc.query("SELECT gift_date, gift_streak FROM users WHERE id = ?", (rs, i) -> {
            Map<String, Object> m = new HashMap<>();
            Date d = rs.getDate("gift_date");
            m.put("date", d == null ? null : d.toLocalDate());
            m.put("streak", rs.getInt("gift_streak"));
            return m;
        }, uid);
        return l.isEmpty() ? null : l.get(0);
    }

    public Map<String, Object> giftJson(long uid) {
        Map<String, Object> r = giftRow(uid);
        LocalDate last = r == null ? null : (LocalDate) r.get("date");
        int streak = giftStreak(uid);
        boolean available = last == null || !last.equals(today());
        int nextDay = available ? (streak % 7) + 1 : streak;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("available", available);
        m.put("streak", streak);
        m.put("day", nextDay);                     // bugun olinadigan (yoki olingan) kun
        m.put("reward", SOVGA[Math.max(0, Math.min(6, nextDay - 1))]);
        m.put("rewards", SOVGA);
        // ertangi sovg'agacha (Toshkent vaqti bilan yarim tun)
        ZonedDateTime midnight = today().plusDays(1).atStartOfDay(ZONA);
        m.put("nextAt", midnight.toInstant().toEpochMilli());
        return m;
    }

    /** Kunlik sovg'ani olish. Bugun olingan bo'lsa — xato. */
    public synchronized Map<String, Object> claimGift(long uid) {
        Map<String, Object> r = giftRow(uid);
        if (r == null) throw new IllegalArgumentException("Foydalanuvchi topilmadi");
        LocalDate last = (LocalDate) r.get("date");
        LocalDate t = today();
        if (t.equals(last)) throw new IllegalStateException("Bugungi sovg'ani olgansiz — ertaga qaytib keling!");
        int streak = (last != null && last.equals(t.minusDays(1))) ? ((int) r.get("streak") % 7) + 1 : 1;
        int reward = SOVGA[streak - 1];
        jdbc.update("UPDATE users SET gift_date = ?, gift_streak = ?, coins = coins + ? WHERE id = ?",
                Date.valueOf(t), streak, reward, uid);
        checkAchievements(uid);
        Map<String, Object> m = new LinkedHashMap<>(giftJson(uid));
        m.put("claimed", reward);
        m.put("coins", coins(uid));
        return m;
    }

    // ══ reyting (faxriy taxta) ══

    public enum Davr { RATING, WEEK, ALL, COINS }

    public Map<String, Object> leaderboard(Davr davr, Long meId) {
        List<Map<String, Object>> rows;
        if (davr == Davr.RATING) {
            // ELO reyting bali — faqat onlayn (kamida 2 odam) o'ynaganlar
            rows = jdbc.query("""
                    SELECT u.id, u.display_name, u.photo_url, u.coins, s.rating, s.games, s.wins
                    FROM user_stats s JOIN users u ON u.id = s.user_id
                    WHERE s.online_games > 0
                    ORDER BY s.rating DESC, s.wins DESC, u.id
                    LIMIT 500""",
                    (rs, i) -> row(rs.getLong("id"), rs.getString("display_name"), rs.getString("photo_url"),
                            rs.getInt("games"), rs.getInt("wins"), rs.getLong("coins"), rs.getInt("rating")));
        } else if (davr == Davr.COINS) {
            rows = jdbc.query("SELECT id, display_name, photo_url, coins FROM users ORDER BY coins DESC, id LIMIT 500",
                    (rs, i) -> row(rs.getLong("id"), rs.getString("display_name"), rs.getString("photo_url"),
                            0, 0, rs.getLong("coins"), 0));
        } else {
            Instant since = davr == Davr.WEEK
                    ? today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(ZONA).toInstant()
                    : Instant.EPOCH;
            rows = jdbc.query("""
                    SELECT u.id, u.display_name, u.photo_url, u.coins, COUNT(*) AS games,
                           SUM(CASE WHEN p.place = 1 THEN 1 ELSE 0 END) AS wins
                    FROM game_result_players p
                    JOIN game_results r ON r.id = p.result_id
                    JOIN users u ON u.id = p.user_id
                    WHERE r.finished_at >= ?
                    GROUP BY u.id, u.display_name, u.photo_url, u.coins
                    ORDER BY wins DESC, games DESC, u.id
                    LIMIT 500""",
                    (rs, i) -> row(rs.getLong("id"), rs.getString("display_name"), rs.getString("photo_url"),
                            rs.getInt("games"), rs.getInt("wins"), rs.getLong("coins"), 0),
                    Timestamp.from(since));
        }
        Map<String, Object> me = null;
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).put("place", i + 1);
            if (meId != null && ("u" + meId).equals(rows.get(i).get("id"))) me = rows.get(i);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", davr.name());
        out.put("top", rows.subList(0, Math.min(50, rows.size())));
        out.put("me", me);
        return out;
    }

    private static Map<String, Object> row(long id, String name, String photo, int games, int wins, long coins, int rating) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "u" + id);
        m.put("name", name);
        m.put("photoUrl", photo);
        m.put("games", games);
        m.put("wins", wins);
        m.put("coins", coins);
        m.put("rating", rating);
        return m;
    }

    // ══ profil ══

    public Map<String, Object> profile(long uid, boolean self) {
        List<Map<String, Object>> l = jdbc.query("SELECT id, display_name, photo_url, tg_username, is_guest, coins, created_at FROM users WHERE id = ?",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", "u" + rs.getLong("id"));
                    m.put("name", rs.getString("display_name"));
                    m.put("photoUrl", rs.getString("photo_url"));
                    m.put("tgUsername", rs.getString("tg_username"));
                    m.put("guest", rs.getBoolean("is_guest"));
                    m.put("coins", rs.getLong("coins"));
                    Timestamp c = rs.getTimestamp("created_at");
                    m.put("since", c == null ? null : c.toInstant().toEpochMilli());
                    return m;
                }, uid);
        if (l.isEmpty()) throw new IllegalArgumentException("Foydalanuvchi topilmadi");
        Map<String, Object> m = l.get(0);
        Statistika s = stats(uid);
        Map<String, Object> st = new LinkedHashMap<>();
        st.put("rating", s.rating());
        st.put("games", s.games());
        st.put("wins", s.wins());
        st.put("winRate", s.winRate());
        st.put("roundsWon", s.roundsWon());
        st.put("bestStreak", s.bestStreak());
        st.put("winStreak", s.winStreak());
        st.put("onlineGames", s.onlineGames());
        st.put("friends", s.friends());
        m.put("stats", st);
        List<Map<String, Object>> ach = achievementsJson(uid, s);
        m.put("achievements", ach);
        m.put("achievementsUnlocked", ach.stream().filter(a -> Boolean.TRUE.equals(a.get("unlocked"))).count());
        m.put("achievementsTotal", ach.size());
        if (self) m.put("gift", giftJson(uid));
        else m.remove("coins");
        return m;
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
