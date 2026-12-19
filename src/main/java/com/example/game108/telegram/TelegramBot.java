package com.example.game108.telegram;

import com.example.game108.auth.BotLoginService;
import com.example.game108.auth.UserRepository;
import com.example.game108.model.GameState;
import com.example.game108.model.Player;
import com.example.game108.service.GameEndListener;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Telegram bot: /start (o'yinni ochish), bot orqali kirish (login_KOD), stolga taklif (stol_KOD_KALIT),
 * /yordam, o'yin natijasi xabari. Long polling — telegram.polling=true bo'lsa.
 * Diqqat: bitta token bilan faqat BITTA joyda polling ishlashi mumkin (aks holda 409 Conflict).
 */
@Slf4j
@Component
public class TelegramBot implements GameEndListener {

    private final TelegramApi api;
    private final BotLoginService botLogin;
    private final UserRepository users;
    private final boolean polling;
    private final String publicUrl;
    private volatile String username;

    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tg-sender"); t.setDaemon(true); return t;
    });
    private volatile boolean running = false;
    private Thread poller;

    public TelegramBot(TelegramApi api, BotLoginService botLogin, UserRepository users,
                       @Value("${telegram.polling:false}") boolean polling,
                       @Value("${telegram.bot-username:}") String username,
                       @Value("${app.public-url:}") String publicUrl) {
        this.api = api;
        this.botLogin = botLogin;
        this.users = users;
        this.polling = polling;
        this.username = username == null || username.isBlank() ? null : username.trim().replace("@", "");
        this.publicUrl = publicUrl == null ? "" : publicUrl.trim().replaceAll("/+$", "");
    }

    /** Bot username'i (sozlamada bo'lmasa getMe'dan) */
    public String getUsername() { return username; }

    public boolean isEnabled() { return api.isEnabled(); }

    @EventListener(ApplicationReadyEvent.class)
    public void startUp() {
        if (!api.isEnabled()) { log.info("Telegram bot o'chiq (token yo'q)"); return; }
        try {
            if (username == null) username = api.call("getMe", Map.of()).path("username").asText(null);
            log.info("Telegram bot: @{}", username);
        } catch (Exception e) {
            log.warn("Telegram getMe ishlamadi: {}", e.getMessage());
        }
        if (!polling) { log.info("Telegram polling o'chiq (telegram.polling=false)"); return; }
        running = true;
        poller = new Thread(this::pollLoop, "tg-poller");
        poller.setDaemon(true);
        poller.start();
    }

    @PreDestroy
    public void stop() {
        running = false;
        if (poller != null) poller.interrupt();
        sender.shutdownNow();
    }

    // ══ polling ══

    private void pollLoop() {
        try {
            api.call("deleteWebhook", Map.of("drop_pending_updates", false));
            api.call("setMyCommands", Map.of("commands", List.of(
                    Map.of("command", "start", "description", "O'yinni ochish"),
                    Map.of("command", "yordam", "description", "Qoidalar qisqacha"))));
            if (publicUrl.startsWith("https://")) {
                api.call("setChatMenuButton", Map.of("menu_button", Map.of(
                        "type", "web_app", "text", "O'ynash", "web_app", Map.of("url", publicUrl + "/"))));
            }
        } catch (Exception e) {
            log.warn("Bot sozlamalarini o'rnatib bo'lmadi: {}", e.getMessage());
        }

        long offset = 0;
        while (running) {
            try {
                JsonNode updates = api.call("getUpdates",
                        Map.of("offset", offset, "timeout", 25, "allowed_updates", List.of("message")), 40);
                for (JsonNode u : updates) {
                    offset = Math.max(offset, u.path("update_id").asLong() + 1);
                    try { handleUpdate(u); }
                    catch (Exception e) { log.warn("Bot xabarini qayta ishlashda xato: {}", e.toString()); }
                }
            } catch (TelegramApi.TelegramException e) {
                if (!running) break;
                if (e.code == 409) {
                    log.warn("Telegram 409: bu bot boshqa joyda ham ishlayapti — 30 s kutamiz");
                    sleep(30_000);
                } else {
                    log.warn("getUpdates xatosi: {}", e.getMessage());
                    sleep(5_000);
                }
            }
        }
    }

    // ══ xabarlar ══

    /** Bitta update (test uchun ham ochiq) */
    public void handleUpdate(JsonNode update) {
        JsonNode msg = update.path("message");
        if (msg.isMissingNode()) return;
        if (!"private".equals(msg.path("chat").path("type").asText())) return;
        long chatId = msg.path("chat").path("id").asLong();
        JsonNode from = msg.path("from");
        String text = msg.path("text").asText("").trim();

        if (text.startsWith("/start")) {
            String arg = text.length() > 6 ? text.substring(6).trim() : "";
            if (arg.startsWith("login_")) {
                boolean ok = botLogin.confirm(arg.substring(6), from.path("id").asLong(),
                        str(from, "username"), str(from, "first_name"), str(from, "last_name"));
                send(chatId, ok
                        ? "✅ Kirish tasdiqlandi! Saytga qayting — o'yin ochildi."
                        : "⌛ Bu havola eskirgan. Saytda «Telegram orqali kirish»ni qayta bosing.", null);
                return;
            }
            if (arg.startsWith("stol_")) {
                String[] a = arg.split("_");
                String code = a.length > 1 ? a[1].replaceAll("[^A-Za-z0-9]", "").toUpperCase() : "";
                String key = a.length > 2 ? a[2].replaceAll("[^A-Za-z0-9]", "") : "";
                String path = "/?stol=" + code + (key.isEmpty() ? "" : "&taklif=" + key);
                send(chatId, "🃏 Sizni 108 o'yiniga taklif qilishdi! Stol: " + code, path);
                return;
            }
            send(chatId, "🃏 Game 108 — o'zbekcha «108» karta o'yini.\n\n"
                    + "Do'stlar bilan yoki botlarga qarshi onlayn o'ynang: tez o'yin, o'z stolingiz, "
                    + "parolli stol va taklif havolalari.", "/");
            return;
        }
        if (text.startsWith("/yordam") || text.startsWith("/help")) {
            send(chatId, """
                    📖 Qisqacha qoidalar
                    • Kartani mast yoki qiymati bo'yicha yuring; mos karta bo'lmasa — 1 ta karta oling, keyin «Yo'q».
                    • 6 → keyingisiga +1, 7 → +2, K♠ → +4 karta (6 ga 6, 7 ga 7 bilan javob beriladi).
                    • 8 — yana o'zingiz yurasiz (8 bilan tugatib bo'lmaydi).
                    • Tuz (A) — keyingi o'yinchi navbatni o'tkazadi.
                    • Dama (Q) — istalgan kartaga, mastni o'zingiz tanlaysiz. Dama bilan tugatsangiz −20, Q♠ bilan −40.
                    • Raund oxirida qo'ldagi kartalar ballga qo'shiladi (9 lar hisoblanmaydi).
                    • Ball aynan 107 bo'lsa — 0 ga qaytadi. Kimdir 108 ga yetsa o'yin tugaydi, eng kam ball yutadi.""", "/");
            return;
        }
        send(chatId, "O'yinni ochish uchun /start bosing.", "/");
    }

    /**
     * Xabar yuborish. path berilsa: https manzilda — Mini App tugmasi; localhost'da — matnga havola
     * (Telegram localhost havolali tugmalarni qabul qilmaydi).
     */
    void send(long chatId, String text, String path) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("chat_id", chatId);
        if (path != null && publicUrl.startsWith("https://")) {
            p.put("text", text);
            p.put("reply_markup", Map.of("inline_keyboard", List.of(List.of(
                    Map.of("text", "🃏 O'ynash", "web_app", Map.of("url", publicUrl + path))))));
        } else if (path != null && !publicUrl.isEmpty()) {
            p.put("text", text + "\n\n🔗 " + publicUrl + path);
        } else {
            p.put("text", text);
        }
        try { api.call("sendMessage", p); }
        catch (Exception e) { log.debug("sendMessage xatosi: {}", e.getMessage()); }
    }

    /** Do'st stolga chaqirdi — bot orqali xabar (fonda yuboriladi) */
    public void sendInvite(long chatId, String fromName, String gameId, String inviteKey) {
        if (!api.isEnabled()) return;
        String path = "/?stol=" + gameId + (inviteKey != null ? "&taklif=" + inviteKey : "");
        sender.submit(() -> send(chatId, "👥 " + fromName + " sizni 108 o'yiniga chaqiryapti!\nStol: " + gameId, path));
    }

    // ══ o'yin natijasi ══

    @Override
    public void gameEnded(GameState state) {
        if (!api.isEnabled()) return;
        List<Player> sorted = state.getPlayers().stream()
                .sorted(Comparator.comparingInt(Player::getTotalScore)).toList();
        String winner = sorted.get(0).getUsername();
        StringBuilder table = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            Player p = sorted.get(i);
            table.append(i == 0 ? "🥇 " : (i + 1) + ". ").append(p.getUsername())
                    .append(" — ").append(p.getTotalScore()).append(" ball\n");
        }
        for (int i = 0; i < sorted.size(); i++) {
            Player p = sorted.get(i);
            if (p.isBot() || !p.getId().startsWith("u")) continue;
            int place = i + 1;
            long uid;
            try { uid = Long.parseLong(p.getId().substring(1)); } catch (NumberFormatException e) { continue; }
            sender.submit(() -> users.findById(uid).ifPresent(u -> {
                if (u.telegramId() == null) return;
                String head = place == 1 ? "🏆 Tabriklaymiz, siz yutdingiz!" : "🃏 O'yin tugadi. Siz " + place + "-o'rin.";
                send(u.telegramId(), head + "\nG'olib: " + winner + "\n\n" + table, "/");
            }));
        }
    }

    private static String str(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? null : v.asText();
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
