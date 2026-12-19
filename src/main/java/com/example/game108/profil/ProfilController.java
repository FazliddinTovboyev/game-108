package com.example.game108.profil;

import com.example.game108.auth.AuthService;
import com.example.game108.auth.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** Profil, kunlik sovg'a, faxriy taxta va do'stlar API'si (hammasi kirish talab qiladi) */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ProfilController {

    private final AuthService auth;
    private final ProfilService profil;
    private final DostlarService dostlar;
    private final BezakService bezak;

    @GetMapping("/profile")
    public ResponseEntity<?> me(@RequestHeader(value = "Authorization", required = false) String h) {
        return withUser(h, u -> {
            Map<String, Object> m = profil.profile(u.id(), true);
            m.put("equipped", bezak.equipped(u.id()));
            return m;
        });
    }

    @GetMapping("/profile/{playerId}")
    public ResponseEntity<?> other(@RequestHeader(value = "Authorization", required = false) String h,
                                   @PathVariable String playerId) {
        return withUser(h, u -> {
            long id = parseId(playerId);
            Map<String, Object> m = profil.profile(id, id == u.id());
            m.put("friend", id != u.id() && dostlar.friendIds(u.id()).contains(id));
            return m;
        });
    }

    @PostMapping("/gift")
    public ResponseEntity<?> gift(@RequestHeader(value = "Authorization", required = false) String h) {
        return withUser(h, u -> profil.claimGift(u.id()));
    }

    @GetMapping("/leaderboard")
    public ResponseEntity<?> leaderboard(@RequestHeader(value = "Authorization", required = false) String h,
                                         @RequestParam(defaultValue = "WEEK") String period) {
        ProfilService.Davr d;
        try { d = ProfilService.Davr.valueOf(period.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { d = ProfilService.Davr.WEEK; }
        ProfilService.Davr davr = d;
        return withUser(h, u -> profil.leaderboard(davr, u.id()));
    }

    @GetMapping("/friends")
    public ResponseEntity<?> friends(@RequestHeader(value = "Authorization", required = false) String h) {
        return withUser(h, u -> dostlar.list(u.id()));
    }

    @GetMapping("/users/search")
    public ResponseEntity<?> search(@RequestHeader(value = "Authorization", required = false) String h,
                                    @RequestParam(defaultValue = "") String q) {
        return withUser(h, u -> dostlar.search(u.id(), q));
    }

    @PostMapping("/friends/{playerId}")
    public ResponseEntity<?> add(@RequestHeader(value = "Authorization", required = false) String h,
                                 @PathVariable String playerId) {
        return withUser(h, u -> { dostlar.add(u.id(), parseId(playerId)); return Map.of("ok", true); });
    }

    @DeleteMapping("/friends/{playerId}")
    public ResponseEntity<?> remove(@RequestHeader(value = "Authorization", required = false) String h,
                                    @PathVariable String playerId) {
        return withUser(h, u -> { dostlar.remove(u.id(), parseId(playerId)); return Map.of("ok", true); });
    }

    @PostMapping("/friends/{playerId}/invite")
    public ResponseEntity<?> invite(@RequestHeader(value = "Authorization", required = false) String h,
                                    @PathVariable String playerId) {
        return withUser(h, u -> dostlar.invite(u.id(), parseId(playerId)));
    }

    // ── bezaklar do'koni (faqat virtual tanga) ──

    @GetMapping("/shop")
    public ResponseEntity<?> shop(@RequestHeader(value = "Authorization", required = false) String h) {
        return withUser(h, u -> bezak.shop(u.id()));
    }

    @PostMapping("/shop/{code}/buy")
    public ResponseEntity<?> buy(@RequestHeader(value = "Authorization", required = false) String h,
                                 @PathVariable String code) {
        return withUser(h, u -> bezak.buy(u.id(), code));
    }

    @PostMapping("/shop/{code}/use")
    public ResponseEntity<?> use(@RequestHeader(value = "Authorization", required = false) String h,
                                 @PathVariable String code) {
        return withUser(h, u -> bezak.use(u.id(), code));
    }

    // ── yordamchilar ──

    private ResponseEntity<?> withUser(String header, Function<User, Object> action) {
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
        Optional<User> u = auth.findByToken(token);
        if (u.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Kirish kerak"));
        try {
            return ResponseEntity.ok(action.apply(u.get()));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    static long parseId(String playerId) {
        String s = playerId == null ? "" : playerId.trim();
        if (s.startsWith("u")) s = s.substring(1);
        try { return Long.parseLong(s); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Noto'g'ri foydalanuvchi"); }
    }
}
