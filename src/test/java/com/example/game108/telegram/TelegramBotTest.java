package com.example.game108.telegram;

import com.example.game108.auth.AuthService;
import com.example.game108.auth.BotLoginService;
import com.example.game108.auth.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Bot xabarlarini Telegram'ga chiqmasdan sinaymiz (TelegramApi soxta) */
@SpringBootTest
class TelegramBotTest {

    @Autowired AuthService auth;
    @Autowired BotLoginService botLogin;
    @Autowired UserRepository users;

    private final ObjectMapper om = new ObjectMapper();
    private final List<Map<String, ?>> sent = new ArrayList<>();
    private TelegramBot bot;

    @BeforeEach
    void tayyorla() {
        sent.clear();
        TelegramApi fake = new TelegramApi("1:fake", om) {
            @Override
            public JsonNode call(String method, Map<String, ?> params, int timeoutSeconds) {
                if (method.equals("sendMessage")) sent.add(params);
                return om.createObjectNode();
            }
        };
        bot = new TelegramBot(fake, botLogin, users, false, "test_bot", "https://game.example.uz");
    }

    private JsonNode update(long userId, String text) throws Exception {
        return om.readTree("""
                {"update_id":1,"message":{"message_id":5,"text":%s,
                 "chat":{"id":%d,"type":"private"},
                 "from":{"id":%d,"first_name":"Ali","last_name":"Valiyev","username":"ali_v"}}}
                """.formatted(om.writeValueAsString(text), userId, userId));
    }

    @Test
    void bot_orqali_kirish_tasdiqlanadi_va_token_bir_marta_beriladi() throws Exception {
        String code = botLogin.start();
        assertEquals(BotLoginService.Status.PENDING, botLogin.status(code).status());

        bot.handleUpdate(update(777001, "/start login_" + code));
        assertTrue(sent.get(0).get("text").toString().contains("tasdiqlandi"));

        BotLoginService.Result r = botLogin.status(code);
        assertEquals(BotLoginService.Status.OK, r.status());
        assertEquals("Ali Valiyev", r.login().user().displayName());
        assertEquals(777001L, r.login().user().telegramId());
        assertTrue(auth.findByToken(r.login().token()).isPresent());

        // ikkinchi marta olinmaydi
        assertEquals(BotLoginService.Status.EXPIRED, botLogin.status(code).status());
    }

    @Test
    void notogri_kod_rad_etiladi() throws Exception {
        bot.handleUpdate(update(777002, "/start login_yoqkod"));
        assertTrue(sent.get(0).get("text").toString().contains("eskirgan"));
    }

    @Test
    void stolga_taklif_mini_app_tugmasi_bilan() throws Exception {
        bot.handleUpdate(update(777003, "/start stol_abc123_KEY9"));
        Map<String, ?> m = sent.get(0);
        assertTrue(m.get("text").toString().contains("ABC123"));
        String markup = om.writeValueAsString(m.get("reply_markup"));
        assertTrue(markup.contains("https://game.example.uz/?stol=ABC123&taklif=KEY9"), markup);
        assertTrue(markup.contains("web_app"));
    }

    @Test
    void start_va_yordam() throws Exception {
        bot.handleUpdate(update(777004, "/start"));
        bot.handleUpdate(update(777004, "/yordam"));
        assertEquals(2, sent.size());
        assertTrue(sent.get(1).get("text").toString().contains("107"));
    }

    @Test
    void localhost_manzilda_tugma_emas_matnda_havola() throws Exception {
        TelegramApi fake = new TelegramApi("1:fake", om) {
            @Override
            public JsonNode call(String method, Map<String, ?> params, int timeoutSeconds) {
                sent.add(params);
                return om.createObjectNode();
            }
        };
        TelegramBot local = new TelegramBot(fake, botLogin, users, false, "test_bot", "http://localhost:8099");
        local.handleUpdate(update(777005, "/start"));
        assertNull(sent.get(0).get("reply_markup"));
        assertTrue(sent.get(0).get("text").toString().contains("http://localhost:8099/"));
    }

    @Test
    void guruh_xabarlari_eʼtiborsiz() throws Exception {
        JsonNode u = om.readTree("""
                {"update_id":2,"message":{"text":"/start","chat":{"id":-100,"type":"group"},"from":{"id":1}}}""");
        bot.handleUpdate(u);
        assertTrue(sent.isEmpty());
    }
}
