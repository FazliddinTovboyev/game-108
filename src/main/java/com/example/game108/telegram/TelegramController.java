package com.example.game108.telegram;

import com.example.game108.auth.AuthService;
import com.example.game108.auth.User;
import com.example.game108.model.GameState;
import com.example.game108.service.GameService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

/** Mini App uchun: stolga taklifni Telegram'ning "Ulashish" oynasi bilan yuborish */
@RestController
@RequestMapping("/api/telegram")
@RequiredArgsConstructor
public class TelegramController {

    private final AuthService auth;
    private final GameService games;
    private final TelegramBot bot;

    @PostMapping("/share-invite")
    public ResponseEntity<?> shareInvite(@RequestHeader(value = "Authorization", required = false) String h,
                                         @RequestBody(required = false) Map<String, Object> body) {
        String token = h != null && h.startsWith("Bearer ") ? h.substring(7).trim() : null;
        Optional<User> ou = auth.findByToken(token);
        if (ou.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Kirish kerak"));
        User u = ou.get();
        try {
            if (u.telegramId() == null) throw new IllegalStateException("Telegram orqali kirish kerak");
            GameState g = games.getGameOrNull(games.tableOf(u.playerId()));
            if (g == null) throw new IllegalStateException("Avval stol yarating yoki stolga o'tiring");
            if (g.isPractice()) throw new IllegalStateException("Mashq o'yiniga taklif qilib bo'lmaydi");
            String lang = body == null || body.get("lang") == null ? null : body.get("lang").toString();
            String id = bot.prepareInvite(u.telegramId(), u.displayName(), g.getGameId(), g.getInviteKey(), lang);
            return ResponseEntity.ok(Map.of("id", id));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        } catch (TelegramApi.TelegramException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("message", "Telegram: " + e.getMessage()));
        }
    }
}
