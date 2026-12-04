package com.example.game108.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class UserRepository {

    private final JdbcTemplate jdbc;

    private static final RowMapper<User> MAPPER = (rs, i) -> new User(
            rs.getLong("id"),
            (Long) rs.getObject("telegram_id", Long.class),
            rs.getString("tg_username"),
            rs.getString("display_name"),
            rs.getString("photo_url"),
            rs.getBoolean("is_guest"));

    public Optional<User> findById(long id) {
        List<User> l = jdbc.query("SELECT * FROM users WHERE id = ?", MAPPER, id);
        return l.stream().findFirst();
    }

    public Optional<User> findByTelegramId(long telegramId) {
        List<User> l = jdbc.query("SELECT * FROM users WHERE telegram_id = ?", MAPPER, telegramId);
        return l.stream().findFirst();
    }

    /** Telegram foydalanuvchisini yaratadi yoki ma'lumotini yangilaydi */
    public User upsertTelegram(long telegramId, String tgUsername, String displayName, String photoUrl) {
        Optional<User> old = findByTelegramId(telegramId);
        if (old.isPresent()) {
            jdbc.update("UPDATE users SET tg_username = ?, display_name = ?, photo_url = COALESCE(?, photo_url), " +
                            "last_seen_at = CURRENT_TIMESTAMP WHERE id = ?",
                    tgUsername, displayName, photoUrl, old.get().id());
            return findById(old.get().id()).orElseThrow();
        }
        long id = insert(telegramId, tgUsername, displayName, photoUrl, false);
        return findById(id).orElseThrow();
    }

    public User createGuest(String displayName) {
        long id = insert(null, null, displayName, null, true);
        return findById(id).orElseThrow();
    }

    private long insert(Long telegramId, String tgUsername, String displayName, String photoUrl, boolean guest) {
        GeneratedKeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO users (telegram_id, tg_username, display_name, photo_url, is_guest) " +
                            "VALUES (?, ?, ?, ?, ?)", new String[]{"id"});
            ps.setObject(1, telegramId);
            ps.setString(2, tgUsername);
            ps.setString(3, displayName);
            ps.setString(4, photoUrl);
            ps.setBoolean(5, guest);
            return ps;
        }, kh);
        return kh.getKey().longValue();
    }

    // ── Sessiyalar ──

    public void createSession(String token, long userId, Instant expiresAt) {
        jdbc.update("INSERT INTO sessions (token, user_id, expires_at) VALUES (?, ?, ?)",
                token, userId, Timestamp.from(expiresAt));
    }

    public Optional<User> findBySession(String token) {
        List<User> l = jdbc.query(
                "SELECT u.* FROM sessions s JOIN users u ON u.id = s.user_id " +
                        "WHERE s.token = ? AND s.expires_at > ?",
                MAPPER, token, Timestamp.from(Instant.now()));
        return l.stream().findFirst();
    }

    public void deleteSession(String token) {
        jdbc.update("DELETE FROM sessions WHERE token = ?", token);
    }

    public int deleteExpiredSessions() {
        return jdbc.update("DELETE FROM sessions WHERE expires_at < ?", Timestamp.from(Instant.now()));
    }

    public void touch(long userId) {
        jdbc.update("UPDATE users SET last_seen_at = CURRENT_TIMESTAMP WHERE id = ?", userId);
    }
}
