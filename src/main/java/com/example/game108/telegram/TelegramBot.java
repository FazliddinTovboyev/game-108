package com.example.game108.telegram;

import com.example.game108.auth.BotLoginService;
import com.example.game108.auth.UserRepository;
import com.example.game108.model.GameState;
import com.example.game108.model.Player;
import com.example.game108.service.GameEndListener;
import com.example.game108.service.GameService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Telegram bot: /start (o'yinni ochish), bot orqali kirish (login_KOD), stolga taklif (stol_KOD_KALIT),
 * mashq (mashq), /yordam, o'yin natijasi xabari, inline rejim (@bot — taklif kartochkasi) va
 * Mini App'dan ulashish uchun tayyor xabar (savePreparedInlineMessage). Matnlar uz/ru/en — {@link BotMatn}.
 * Long polling — telegram.polling=true bo'lsa.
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
    /** BotFather'da inline rejim yoqilganmi (getMe) — yoqilmagan bo'lsa "taklif" tugmasi chiqmaydi */
    private volatile boolean inlineEnabled = false;
    /** true: havolalar t.me/BOT?startapp=... (BotFather'da asosiy Mini App sozlangan bo'lsa — darhol o'yin ochiladi) */
    private boolean startApp = false;
    private ObjectProvider<GameService> games;

    @Autowired(required = false)
    void setGames(ObjectProvider<GameService> games) { this.games = games; }

    @Value("${telegram.startapp:false}")
    void setStartApp(boolean v) { this.startApp = v; }

    void setInlineEnabled(boolean v) { this.inlineEnabled = v; }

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

    /** Havolalar startapp bilan (asosiy Mini App) */
    public boolean isStartApp() { return startApp; }

    @EventListener(ApplicationReadyEvent.class)
    public void startUp() {
        if (!api.isEnabled()) { log.info("Telegram bot o'chiq (token yo'q)"); return; }
        try {
            JsonNode me = api.call("getMe", Map.of());
            if (username == null) username = me.path("username").asText(null);
            inlineEnabled = me.path("supports_inline_queries").asBoolean(false);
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
            // buyruqlar va tavsif: standart (o'zbekcha) + ru, en
            for (String lc : new String[]{"", "ru", "en"}) {
                int t = BotMatn.til(lc);
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("commands", List.of(
                        Map.of("command", "start", "description", BotMatn.get("cmd_start", t)),
                        Map.of("command", "yordam", "description", BotMatn.get("cmd_help", t))));
                if (!lc.isEmpty()) c.put("language_code", lc);
                api.call("setMyCommands", c);
                Map<String, Object> d = new LinkedHashMap<>(Map.of("description", BotMatn.get("desc", t)));
                Map<String, Object> sd = new LinkedHashMap<>(Map.of("short_description", BotMatn.get("short_desc", t)));
                if (!lc.isEmpty()) { d.put("language_code", lc); sd.put("language_code", lc); }
                api.call("setMyDescription", d);
                api.call("setMyShortDescription", sd);
            }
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
                        Map.of("offset", offset, "timeout", 25, "allowed_updates", List.of("message", "inline_query")), 40);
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
        if (update.has("inline_query")) { handleInline(update.path("inline_query")); return; }
        JsonNode msg = update.path("message");
        if (msg.isMissingNode()) return;
        if (!"private".equals(msg.path("chat").path("type").asText())) return;
        long chatId = msg.path("chat").path("id").asLong();
        JsonNode from = msg.path("from");
        String text = msg.path("text").asText("").trim();
        int t = BotMatn.til(str(from, "language_code"));

        if (text.startsWith("/start")) {
            String arg = text.length() > 6 ? text.substring(6).trim() : "";
            if (arg.startsWith("login_")) {
                boolean ok = botLogin.confirm(arg.substring(6), from.path("id").asLong(),
                        str(from, "username"), str(from, "first_name"), str(from, "last_name"));
                send(chatId, BotMatn.get(ok ? "login_ok" : "login_old", t), null);
                return;
            }
            if (arg.startsWith("stol_")) {
                String[] a = arg.split("_");
                String code = a.length > 1 ? a[1].replaceAll("[^A-Za-z0-9]", "").toUpperCase() : "";
                String key = a.length > 2 ? a[2].replaceAll("[^A-Za-z0-9]", "") : "";
                String path = "/?stol=" + code + (key.isEmpty() ? "" : "&taklif=" + key);
                send(chatId, BotMatn.get("invited", t, code), path, t);
                return;
            }
            if (arg.equals("mashq")) {
                send(chatId, BotMatn.get("start", t), "/?mashq=1", t);
                return;
            }
            sendStart(chatId, t);
            return;
        }
        if (text.startsWith("/yordam") || text.startsWith("/help")) {
            send(chatId, BotMatn.get("help", t), "/", t);
            return;
        }
        send(chatId, BotMatn.get("other", t), "/", t);
    }

    /**
     * Xabar yuborish. path berilsa: https manzilda — Mini App tugmasi; localhost'da — matnga havola
     * (Telegram localhost havolali tugmalarni qabul qilmaydi).
     */
    void send(long chatId, String text, String path) { send(chatId, text, path, 0); }

    void send(long chatId, String text, String path, int t) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("chat_id", chatId);
        if (path != null && publicUrl.startsWith("https://")) {
            p.put("text", text);
            p.put("reply_markup", Map.of("inline_keyboard", List.of(List.of(
                    Map.of("text", BotMatn.get("play", t), "web_app", Map.of("url", publicUrl + path))))));
        } else if (path != null && !publicUrl.isEmpty()) {
            p.put("text", text + "\n\n🔗 " + publicUrl + path);
        } else {
            p.put("text", text);
        }
        try { api.call("sendMessage", p); }
        catch (Exception e) { log.debug("sendMessage xatosi: {}", e.getMessage()); }
    }

    /** /start: o'ynash, mashq va (inline yoqilgan bo'lsa) do'stni taklif qilish tugmalari */
    private void sendStart(long chatId, int t) {
        if (!publicUrl.startsWith("https://")) { send(chatId, BotMatn.get("start", t), "/", t); return; }
        List<List<Map<String, Object>>> rows = new ArrayList<>();
        rows.add(List.of(Map.of("text", BotMatn.get("play", t), "web_app", Map.of("url", publicUrl + "/"))));
        rows.add(List.of(Map.of("text", BotMatn.get("practice", t), "web_app", Map.of("url", publicUrl + "/?mashq=1"))));
        if (inlineEnabled) rows.add(List.of(Map.of("text", BotMatn.get("invite_btn", t), "switch_inline_query", "")));
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("chat_id", chatId);
        p.put("text", BotMatn.get("start", t));
        p.put("reply_markup", Map.of("inline_keyboard", rows));
        try { api.call("sendMessage", p); }
        catch (Exception e) { log.debug("sendMessage xatosi: {}", e.getMessage()); }
    }

    // ══ inline rejim va ulashish ══

    /** Taklif havolasi: bot orqali (start) yoki to'g'ridan-to'g'ri Mini App (startapp) */
    String inviteLink(String gameId, String inviteKey) {
        String arg = gameId == null ? "" : "stol_" + gameId + (inviteKey == null || inviteKey.isEmpty() ? "" : "_" + inviteKey);
        String u = "https://t.me/" + username;
        if (startApp) return arg.isEmpty() ? u + "?startapp" : u + "?startapp=" + arg;
        return arg.isEmpty() ? u + "?start=play" : u + "?start=" + arg;
    }

    /** Taklif kartochkasi (inline natija / tayyor xabar): matn va "Stolga o'tirish" tugmasi */
    Map<String, Object> inviteArticle(String id, String title, String desc, String text, String link, int t, boolean table) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("type", "article");
        r.put("id", id);
        r.put("title", title);
        r.put("description", desc);
        r.put("input_message_content", Map.of("message_text", text));
        r.put("reply_markup", Map.of("inline_keyboard", List.of(List.of(
                Map.of("text", BotMatn.get(table ? "join_btn" : "play", t), "url", link)))));
        return r;
    }

    /** @bot [STOL_KODI] — istalgan chatga taklif yuborish */
    void handleInline(JsonNode q) {
        String qid = q.path("id").asText();
        int t = BotMatn.til(str(q.path("from"), "language_code"));
        String code = q.path("query").asText("").trim().replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        List<Map<String, Object>> results = new ArrayList<>();
        GameState g = code.length() == 6 && games != null ? Optional.ofNullable(games.getIfAvailable())
                .map(s -> s.getGameOrNull(code)).orElse(null) : null;
        if (g != null && g.getPhase() == GameState.Phase.WAITING && !g.isFull() && !g.isPractice()) {
            results.add(inviteArticle("t_" + code, BotMatn.get("inl_table_title", t, code),
                    BotMatn.get("inl_table_desc", t, g.getPlayers().size(), g.getMaxPlayers()),
                    BotMatn.get("inl_table_text", t, code), inviteLink(code, g.getInviteKey()), t, true));
        }
        results.add(inviteArticle("play", BotMatn.get("inl_title", t), BotMatn.get("inl_desc", t),
                BotMatn.get("inl_text", t), inviteLink(null, null), t, false));
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("inline_query_id", qid);
        p.put("results", results);
        p.put("cache_time", 0);
        p.put("is_personal", true);
        try { api.call("answerInlineQuery", p); }
        catch (Exception e) { log.debug("answerInlineQuery xatosi: {}", e.getMessage()); }
    }

    /**
     * Mini App'dagi "Ulashish" uchun tayyor xabar (Bot API 8.0 savePreparedInlineMessage).
     * Mijoz Telegram.WebApp.shareMessage(id) bilan chat tanlash oynasini ochadi.
     * @return tayyor xabar id'si
     */
    public String prepareInvite(long telegramUserId, String fromName, String gameId, String inviteKey, String lang) {
        if (!api.isEnabled() || username == null) throw new IllegalStateException("Telegram bot sozlanmagan");
        int t = BotMatn.til(lang);
        Map<String, Object> art = inviteArticle("s_" + gameId, BotMatn.get("inl_table_title", t, gameId),
                BotMatn.get("inl_desc", t), BotMatn.get("share_text", t, fromName, gameId),
                inviteLink(gameId, inviteKey), t, true);
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("user_id", telegramUserId);
        p.put("result", art);
        p.put("allow_user_chats", true);
        p.put("allow_group_chats", true);
        JsonNode r = api.call("savePreparedInlineMessage", p);
        String id = r.path("id").asText("");
        if (id.isEmpty()) throw new IllegalStateException("Telegram xabarni tayyorlamadi");
        return id;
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
