package com.example.game108.auth;

import org.junit.jupiter.api.Test;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class TelegramVerifierTest {

    private static final String TOKEN = "123456:ABC-test";
    private static final long NOW = 1_800_000_000L;
    private final TelegramVerifier v =
            new TelegramVerifier(TOKEN, Clock.fixed(Instant.ofEpochSecond(NOW), ZoneOffset.UTC));

    private static String sign(Map<String, String> f, byte[] secret) {
        String dcs = new TreeMap<>(f).entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("\n"));
        return HexFormat.of().formatHex(TelegramVerifier.hmac(secret, dcs.getBytes(StandardCharsets.UTF_8)));
    }

    private static String initData(long authDate, boolean tamper) {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("query_id", "AAE1");
        f.put("user", "{\"id\":42,\"first_name\":\"Ali\",\"username\":\"ali\"}");
        f.put("auth_date", String.valueOf(authDate));
        byte[] secret = TelegramVerifier.hmac("WebAppData".getBytes(StandardCharsets.UTF_8),
                TOKEN.getBytes(StandardCharsets.UTF_8));
        String hash = sign(f, secret);
        if (tamper) f.put("user", "{\"id\":43,\"first_name\":\"Ali\"}");
        f.put("hash", hash);
        return f.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    @Test
    void mini_app_togri_imzo_qabul_qilinadi() {
        Map<String, String> f = v.verifyWebAppInitData(initData(NOW - 60, false));
        assertTrue(f.get("user").contains("\"id\":42"));
    }

    @Test
    void mini_app_ozgartirilgan_malumot_rad_etiladi() {
        assertThrows(IllegalArgumentException.class, () -> v.verifyWebAppInitData(initData(NOW - 60, true)));
    }

    @Test
    void mini_app_eskirgan_malumot_rad_etiladi() {
        assertThrows(IllegalArgumentException.class,
                () -> v.verifyWebAppInitData(initData(NOW - TelegramVerifier.MAX_AGE_SECONDS - 10, false)));
    }

    @Test
    void login_widget_imzosi() {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("id", "42");
        f.put("first_name", "Ali");
        f.put("auth_date", String.valueOf(NOW - 5));
        f.put("hash", sign(f, TelegramVerifier.sha256(TOKEN.getBytes(StandardCharsets.UTF_8))));
        assertEquals("42", v.verifyLoginWidget(f).get("id"));

        f.put("first_name", "Vali");
        assertThrows(IllegalArgumentException.class, () -> v.verifyLoginWidget(f));
    }

    @Test
    void token_bolmasa_telegram_ochiq() {
        TelegramVerifier off = new TelegramVerifier("");
        assertFalse(off.isEnabled());
        assertThrows(IllegalStateException.class, () -> off.verifyWebAppInitData("a=b"));
    }

    @Test
    void ism_tozalanadi() {
        assertEquals("Ali Vali", AuthService.cleanName("  Ali   <b>Vali</b> "
                .replace("<b>", "").replace("</b>", "")));
        assertEquals("scriptalert(1)/scrip", AuthService.cleanName("<script>alert(1)</script>"));
        assertNull(AuthService.cleanName(" a "));
        assertEquals(20, AuthService.cleanName("x".repeat(40)).length());
    }
}
