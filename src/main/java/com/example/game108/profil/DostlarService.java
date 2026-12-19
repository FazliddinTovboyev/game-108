package com.example.game108.profil;

import com.example.game108.dto.GameMessage;
import com.example.game108.model.GameState;
import com.example.game108.service.GameService;
import com.example.game108.telegram.TelegramBot;
import com.example.game108.websocket.SessionManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Do'stlar: qidirish, qo'shish/olib tashlash, ro'yxat (onlayn holati bilan), o'yinga chaqirish */
@Service
public class DostlarService {

    static final int MAX_FRIENDS = 200;
    static final long INVITE_COOLDOWN_MS = 20_000;

    private final JdbcTemplate jdbc;
    private final SessionManager sessions;
    private final GameService games;
    private final ProfilService profil;
    private final TelegramBot bot;
    private final Map<String, Long> lastInvite = new ConcurrentHashMap<>();

    @Autowired
    public DostlarService(JdbcTemplate jdbc, SessionManager sessions, GameService games,
                          ProfilService profil, TelegramBot bot) {
        this.jdbc = jdbc; this.sessions = sessions; this.games = games; this.profil = profil; this.bot = bot;
    }

    /** Ism yoki Telegram username bo'yicha qidirish (kamida 2 belgi) */
    public List<Map<String, Object>> search(long me, String q) {
        String t = q == null ? "" : q.trim();
        if (t.startsWith("@")) t = t.substring(1);
        if (t.codePointCount(0, t.length()) < 2) return List.of();
        String like = "%" + t.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        Set<Long> mine = friendIds(me);
        return jdbc.query("""
                SELECT id, display_name, photo_url, tg_username, is_guest FROM users
                WHERE id <> ? AND (LOWER(tg_username) LIKE ? ESCAPE '\\' OR LOWER(display_name) LIKE ? ESCAPE '\\')
                ORDER BY is_guest, display_name LIMIT 20""",
                (rs, i) -> {
                    long id = rs.getLong("id");
                    Map<String, Object> m = card(id, rs.getString("display_name"), rs.getString("photo_url"),
                            rs.getString("tg_username"), rs.getBoolean("is_guest"));
                    m.put("friend", mine.contains(id));
                    return m;
                }, me, like, like);
    }

    public List<Map<String, Object>> list(long me) {
        List<Map<String, Object>> l = jdbc.query("""
                SELECT u.id, u.display_name, u.photo_url, u.tg_username, u.is_guest FROM friends f
                JOIN users u ON u.id = f.friend_id WHERE f.user_id = ? ORDER BY u.display_name""",
                (rs, i) -> card(rs.getLong("id"), rs.getString("display_name"), rs.getString("photo_url"),
                        rs.getString("tg_username"), rs.getBoolean("is_guest")), me);
        // onlayn va stoldagilar tepada
        l.sort(Comparator.comparingInt(m -> Boolean.TRUE.equals(m.get("online")) ? 0 : 1));
        return l;
    }

    public void add(long me, long friend) {
        if (me == friend) throw new IllegalArgumentException("O'zingizni qo'sha olmaysiz");
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?", Integer.class, friend);
        if (exists == null || exists == 0) throw new IllegalArgumentException("Foydalanuvchi topilmadi");
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM friends WHERE user_id = ?", Integer.class, me);
        if (n != null && n >= MAX_FRIENDS) throw new IllegalStateException("Do'stlar soni chegarasiga yetdingiz");
        link(me, friend);
        link(friend, me);
        profil.checkAchievements(me);
        profil.checkAchievements(friend);
        sessions.sendToPlayer("u" + friend, GameMessage.of("FRIEND_ADDED", null, Map.of(
                "id", "u" + me, "name", name(me))));
    }

    public void remove(long me, long friend) {
        jdbc.update("DELETE FROM friends WHERE (user_id = ? AND friend_id = ?) OR (user_id = ? AND friend_id = ?)",
                me, friend, friend, me);
    }

    /**
     * Do'stni o'zim o'tirgan stolga chaqirish: onlayn bo'lsa — o'yinda oyna chiqadi,
     * Telegram orqali kirgan bo'lsa — bot xabar yuboradi.
     * @return qaysi yo'l bilan yetkazilgani
     */
    public Map<String, Object> invite(long me, long friend) {
        if (!friendIds(me).contains(friend)) throw new IllegalStateException("Avval do'st sifatida qo'shing");
        String gameId = games.tableOf("u" + me);
        GameState s = gameId == null ? null : games.getGameOrNull(gameId);
        if (s == null) throw new IllegalStateException("Avval stol yarating yoki stolga o'tiring");
        if (s.getPhase() != GameState.Phase.WAITING || s.isFull())
            throw new IllegalStateException("Stolda bo'sh joy yo'q yoki o'yin boshlangan");
        if (s.findPlayer("u" + friend) != null) throw new IllegalStateException("Do'stingiz allaqachon stolda");
        String key = me + ":" + friend;
        long now = System.currentTimeMillis();
        Long prev = lastInvite.get(key);
        if (prev != null && now - prev < INVITE_COOLDOWN_MS) throw new IllegalStateException("Biroz kuting — taklif yuborilgan");
        lastInvite.put(key, now);

        String from = name(me);
        boolean online = sessions.isOnline("u" + friend);
        if (online) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("fromId", "u" + me);
            d.put("fromName", from);
            d.put("gameId", s.getGameId());
            d.put("invite", s.getInviteKey());
            d.put("players", s.getPlayers().size());
            d.put("maxPlayers", s.getMaxPlayers());
            sessions.sendToPlayer("u" + friend, GameMessage.of("FRIEND_INVITE", null, d));
        }
        boolean telegram = false;
        Long tg = jdbc.queryForObject("SELECT telegram_id FROM users WHERE id = ?", Long.class, friend);
        if (tg != null && bot.isEnabled()) {
            bot.sendInvite(tg, from, s.getGameId(), s.getInviteKey());
            telegram = true;
        }
        if (!online && !telegram) throw new IllegalStateException("Do'stingiz hozir onlayn emas");
        return Map.of("online", online, "telegram", telegram);
    }

    // ── yordamchilar ──

    private void link(long a, long b) {
        jdbc.update("INSERT INTO friends (user_id, friend_id) SELECT ?, ? WHERE NOT EXISTS " +
                "(SELECT 1 FROM friends WHERE user_id = ? AND friend_id = ?)", a, b, a, b);
    }

    Set<Long> friendIds(long me) {
        return new HashSet<>(jdbc.queryForList("SELECT friend_id FROM friends WHERE user_id = ?", Long.class, me));
    }

    private String name(long id) {
        return jdbc.queryForObject("SELECT display_name FROM users WHERE id = ?", String.class, id);
    }

    private Map<String, Object> card(long id, String name, String photo, String tg, boolean guest) {
        Map<String, Object> m = new LinkedHashMap<>();
        String pid = "u" + id;
        m.put("id", pid);
        m.put("name", name);
        m.put("photoUrl", photo);
        m.put("tgUsername", tg);
        m.put("guest", guest);
        m.put("online", sessions.isOnline(pid));
        m.put("playing", games.tableOf(pid) != null);
        return m;
    }
}
