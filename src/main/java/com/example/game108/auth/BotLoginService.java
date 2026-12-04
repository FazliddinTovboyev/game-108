package com.example.game108.auth;

import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bot orqali kirish (localhost'da ham ishlaydi):
 *  1) sayt kod oladi va t.me/BOT?start=login_KOD ni ochadi;
 *  2) foydalanuvchi botda Start bosadi — bot kodni tasdiqlaydi;
 *  3) sayt holatni so'rab turadi va tokenni oladi (bir marta).
 */
@Service
public class BotLoginService {

    static final long TTL_MS = 10 * 60_000;
    private static final String CHARS = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private record Pending(long createdAt, AuthService.Login login) {}

    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final AuthService auth;

    public BotLoginService(AuthService auth) { this.auth = auth; }

    public String start() {
        cleanup();
        StringBuilder sb = new StringBuilder(24);
        for (int i = 0; i < 24; i++) sb.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
        String code = sb.toString();
        pending.put(code, new Pending(System.currentTimeMillis(), null));
        return code;
    }

    /** Bot Start'ni qabul qildi. Kod topilmasa yoki eskirgan bo'lsa false. */
    public boolean confirm(String code, long tgId, String username, String first, String last) {
        Pending p = code == null ? null : pending.get(code);
        if (p == null || p.login() != null || expired(p)) return false;
        AuthService.Login login = auth.loginTelegram(tgId, username, first, last, null);
        pending.put(code, new Pending(p.createdAt(), login));
        return true;
    }

    public enum Status { PENDING, OK, EXPIRED }

    public record Result(Status status, AuthService.Login login) {}

    /** Sayt so'raydi; tasdiqlangan bo'lsa token bir marta beriladi */
    public Result status(String code) {
        Pending p = code == null ? null : pending.get(code);
        if (p == null || expired(p)) {
            if (p != null) pending.remove(code);
            return new Result(Status.EXPIRED, null);
        }
        if (p.login() == null) return new Result(Status.PENDING, null);
        pending.remove(code);
        return new Result(Status.OK, p.login());
    }

    private boolean expired(Pending p) { return System.currentTimeMillis() - p.createdAt() > TTL_MS; }

    private void cleanup() { pending.values().removeIf(this::expired); }
}
