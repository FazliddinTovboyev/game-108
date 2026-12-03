package com.example.game108.auth;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Telegram ma'lumotlari imzosini tekshiradi:
 *  - Mini App initData:   secret = HMAC_SHA256("WebAppData", botToken)
 *  - Login Widget:        secret = SHA256(botToken)
 * Ikkalasida ham hash = hex(HMAC_SHA256(secret, data_check_string)).
 */
@Component
public class TelegramVerifier {

    /** Imzo shuncha vaqtdan eski bo'lsa qabul qilinmaydi */
    static final long MAX_AGE_SECONDS = 24 * 3600;

    private final String botToken;
    private final Clock clock;

    @Autowired
    public TelegramVerifier(@Value("${telegram.bot-token:}") String botToken) {
        this(botToken, Clock.systemUTC());
    }

    TelegramVerifier(String botToken, Clock clock) {
        this.botToken = botToken == null ? "" : botToken.trim();
        this.clock = clock;
    }

    public boolean isEnabled() { return !botToken.isEmpty(); }

    /** Mini App initData (query string). To'g'ri bo'lsa maydonlar xaritasi, aks holda xato. */
    public Map<String, String> verifyWebAppInitData(String initData) {
        requireEnabled();
        if (initData == null || initData.isBlank())
            throw new IllegalArgumentException("initData bo'sh");
        Map<String, String> fields = new TreeMap<>();
        for (String part : initData.split("&")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String k = URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8);
            String v = URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8);
            fields.put(k, v);
        }
        byte[] secret = hmac("WebAppData".getBytes(StandardCharsets.UTF_8),
                botToken.getBytes(StandardCharsets.UTF_8));
        check(fields, secret);
        return fields;
    }

    /** Login Widget ma'lumotlari (id, first_name, ..., auth_date, hash). */
    public Map<String, String> verifyLoginWidget(Map<String, String> data) {
        requireEnabled();
        Map<String, String> fields = new TreeMap<>();
        data.forEach((k, v) -> { if (v != null) fields.put(k, v); });
        byte[] secret = sha256(botToken.getBytes(StandardCharsets.UTF_8));
        check(fields, secret);
        return fields;
    }

    private void check(Map<String, String> fields, byte[] secret) {
        String hash = fields.remove("hash");
        if (hash == null) throw new IllegalArgumentException("hash yo'q");
        String dataCheck = fields.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("\n"));
        String expected = HexFormat.of().formatHex(hmac(secret, dataCheck.getBytes(StandardCharsets.UTF_8)));
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                hash.toLowerCase().getBytes(StandardCharsets.US_ASCII)))
            throw new IllegalArgumentException("Telegram imzosi noto'g'ri");

        long authDate;
        try { authDate = Long.parseLong(fields.getOrDefault("auth_date", "0")); }
        catch (NumberFormatException e) { authDate = 0; }
        long now = clock.instant().getEpochSecond();
        if (authDate <= 0 || now - authDate > MAX_AGE_SECONDS)
            throw new IllegalArgumentException("Telegram ma'lumoti eskirgan, qayta kiring");
    }

    private void requireEnabled() {
        if (!isEnabled()) throw new IllegalStateException("Telegram orqali kirish sozlanmagan");
    }

    static byte[] hmac(byte[] key, byte[] msg) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(msg);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    static byte[] sha256(byte[] data) {
        try { return MessageDigest.getInstance("SHA-256").digest(data); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
