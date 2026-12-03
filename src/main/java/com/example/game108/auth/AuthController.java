package com.example.game108.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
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

    @Value("${telegram.bot-username:}")
    private String botUsername;

    /** Klient uchun sozlamalar: qaysi kirish usullari yoqilgan */
    @GetMapping("/config")
    public Map<String, Object> config() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("guestLogin", auth.isGuestLoginEnabled());
        m.put("telegramLogin", auth.isTelegramLoginEnabled());
        m.put("botUsername", auth.isTelegramLoginEnabled() ? botUsername : "");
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
