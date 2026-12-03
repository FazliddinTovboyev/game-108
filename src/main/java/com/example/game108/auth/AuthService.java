package com.example.game108.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final TelegramVerifier telegram;
    private final ObjectMapper objectMapper;
    private final boolean guestLogin;
    private final int sessionDays;

    public AuthService(UserRepository users, TelegramVerifier telegram, ObjectMapper objectMapper,
                       @Value("${app.guest-login:true}") boolean guestLogin,
                       @Value("${app.session-days:30}") int sessionDays) {
        this.users = users;
        this.telegram = telegram;
        this.objectMapper = objectMapper;
        this.guestLogin = guestLogin;
        this.sessionDays = sessionDays;
    }

    public record Login(String token, User user) {}

    public boolean isGuestLoginEnabled()    { return guestLogin; }
    public boolean isTelegramLoginEnabled() { return telegram.isEnabled(); }

    /** Telegram Mini App ichidan kirish */
    public Login loginWebApp(String initData) {
        Map<String, String> f = telegram.verifyWebAppInitData(initData);
        String userJson = f.get("user");
        if (userJson == null) throw new IllegalArgumentException("initData'da user yo'q");
        try {
            JsonNode u = objectMapper.readTree(userJson);
            return loginTelegram(u.path("id").asLong(),
                    text(u, "username"), text(u, "first_name"), text(u, "last_name"), text(u, "photo_url"));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("user maydoni noto'g'ri");
        }
    }

    /** Saytdagi Telegram Login Widget orqali kirish */
    public Login loginWidget(Map<String, String> data) {
        Map<String, String> f = telegram.verifyLoginWidget(data);
        long id;
        try { id = Long.parseLong(f.get("id")); }
        catch (Exception e) { throw new IllegalArgumentException("id noto'g'ri"); }
        return loginTelegram(id, f.get("username"), f.get("first_name"), f.get("last_name"), f.get("photo_url"));
    }

    private Login loginTelegram(long tgId, String username, String first, String last, String photo) {
        if (tgId <= 0) throw new IllegalArgumentException("Telegram id noto'g'ri");
        String name = cleanName(((first == null ? "" : first) + " " + (last == null ? "" : last)).trim());
        if (name == null) name = username != null ? cleanName(username) : null;
        if (name == null) name = "O'yinchi " + (tgId % 10000);
        String safePhoto = photo != null && photo.startsWith("https://") && photo.length() <= 500 ? photo : null;
        User user = users.upsertTelegram(tgId, username, name, safePhoto);
        return new Login(newSession(user), user);
    }

    /** Mehmon: faqat ism bilan */
    public Login loginGuest(String rawName) {
        if (!guestLogin) throw new IllegalStateException("Mehmon sifatida kirish o'chirilgan");
        String name = cleanName(rawName);
        if (name == null) throw new IllegalArgumentException("Ism 2–20 belgidan iborat bo'lsin");
        User user = users.createGuest(name);
        return new Login(newSession(user), user);
    }

    public Optional<User> findByToken(String token) {
        if (token == null || token.isBlank() || token.length() > 64) return Optional.empty();
        return users.findBySession(token);
    }

    public void logout(String token) {
        if (token != null) users.deleteSession(token);
    }

    private String newSession(User user) {
        byte[] b = new byte[24];
        RANDOM.nextBytes(b);
        String token = HexFormat.of().formatHex(b);
        users.createSession(token, user.id(), Instant.now().plus(Duration.ofDays(sessionDays)));
        log.info("Kirish: {} ({})", user.displayName(), user.guest() ? "mehmon" : "telegram");
        return token;
    }

    @Scheduled(fixedDelay = 6 * 3600 * 1000L, initialDelay = 60_000L)
    public void cleanupSessions() {
        int n = users.deleteExpiredSessions();
        if (n > 0) log.info("Eskirgan sessiyalar o'chirildi: {}", n);
    }

    /**
     * Ismni tozalaydi: boshqaruv belgilari va &lt;&gt;"'`&amp; olib tashlanadi, bo'shliqlar qisqaradi.
     * 2–20 belgi bo'lmasa null.
     */
    public static String cleanName(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("[\\p{Cntrl}<>\"'`&\\\\]", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (s.codePointCount(0, s.length()) > 20) {
            s = s.substring(0, s.offsetByCodePoints(0, 20)).trim();
        }
        return s.codePointCount(0, s.length()) >= 2 ? s : null;
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }
}
