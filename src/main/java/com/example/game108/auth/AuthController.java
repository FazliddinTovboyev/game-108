package com.example.game108.auth;

import lombok.RequiredArgsConstructor;
import com.example.game108.telegram.TelegramBot;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService auth;
    private final BotLoginService botLogin;
    private final TelegramBot bot;

    /** Klient uchun sozlamalar: qaysi kirish usullari yoqilgan */
    @GetMapping("/config")
    public Map<String, Object> config() {
        String botUsername = bot.getUsername();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("guestLogin", auth.isGuestLoginEnabled());
        m.put("telegramLogin", auth.isTelegramLoginEnabled() && botUsername != null);
        m.put("botUsername", auth.isTelegramLoginEnabled() && botUsername != null ? botUsername : "");
        m.put("startApp", bot.isStartApp());
        return m;
    }

    /** Bot orqali kirish: kod va bot havolasi */
    @PostMapping("/auth/bot-login")
    public ResponseEntity<?> botLoginStart() {
        String u = bot.getUsername();
        if (!auth.isTelegramLoginEnabled() || u == null)
            return ResponseEntity.badRequest().body(Map.of("message", "Telegram orqali kirish sozlanmagan"));
        String code = botLogin.start();
        return ResponseEntity.ok(Map.of("code", code, "url", "https://t.me/" + u + "?start=login_" + code));
    }

    /** Sayt shu yerni so'rab turadi: PENDING | OK (+token) | EXPIRED */
    @GetMapping("/auth/bot-login/{code}")
    public Map<String, Object> botLoginStatus(@PathVariable String code) {
        BotLoginService.Result r = botLogin.status(code);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", r.status().name());
        if (r.login() != null) {
            m.put("token", r.login().token());
            m.put("user", userJson(r.login().user()));
        }
        return m;
    }

    @PostMapping("/auth/telegram-webapp")
    public ResponseEntity<?> webApp(@RequestBody Map<String, String> body) {
        return handle(() -> auth.loginWebApp(body.get("initData")));
    }

    @PostMapping("/auth/telegram-widget")
    public ResponseEntity<?> widget(@RequestBody Map<String, Object> body) {
        Map<String, String> data = new HashMap<>();
        body.forEach((k, v) -> { if (v != null) data.put(k, String.valueOf(v)); });
        return handle(() -> auth.loginWidget(data));
    }

    @PostMapping("/auth/guest")
    public ResponseEntity<?> guest(@RequestBody Map<String, String> body) {
        return handle(() -> auth.loginGuest(body.get("name")));
    }

    @GetMapping("/auth/me")
    public ResponseEntity<?> me(@RequestHeader(value = "Authorization", required = false) String h) {
        return auth.findByToken(bearer(h))
                .<ResponseEntity<?>>map(u -> ResponseEntity.ok(userJson(u)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("message", "Kirish kerak")));
    }

    @PostMapping("/auth/logout")
    public Map<String, Object> logout(@RequestHeader(value = "Authorization", required = false) String h) {
        auth.logout(bearer(h));
        return Map.of("ok", true);
    }

    private ResponseEntity<?> handle(java.util.function.Supplier<AuthService.Login> action) {
        try {
            AuthService.Login l = action.get();
            return ResponseEntity.ok(Map.of("token", l.token(), "user", userJson(l.user())));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    static Map<String, Object> userJson(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.playerId());
        m.put("name", u.displayName());
        m.put("photoUrl", u.photoUrl());
        m.put("guest", u.guest());
        return m;
    }

    static String bearer(String header) {
        if (header == null) return null;
        return header.startsWith("Bearer ") ? header.substring(7).trim() : null;
    }
}
