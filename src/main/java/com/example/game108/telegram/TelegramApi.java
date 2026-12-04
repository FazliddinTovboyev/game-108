package com.example.game108.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/** Telegram Bot API'ga oddiy HTTP chaqiruvlar (JSON). Token log'ga yozilmaydi. */
@Slf4j
@Component
public class TelegramApi {

    private final String token;
    private final ObjectMapper om;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public TelegramApi(@Value("${telegram.bot-token:}") String token, ObjectMapper om) {
        this.token = token == null ? "" : token.trim();
        this.om = om;
    }

    public boolean isEnabled() { return !token.isEmpty(); }

    /** Bot API metodini chaqiradi. ok=false yoki tarmoq xatosida TelegramException. */
    public JsonNode call(String method, Map<String, ?> params, int timeoutSeconds) {
        if (!isEnabled()) throw new TelegramException(0, "Bot tokeni yo'q");
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.telegram.org/bot" + token + "/" + method))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(om.writeValueAsString(params), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode body = om.readTree(res.body());
            if (!body.path("ok").asBoolean()) {
                throw new TelegramException(body.path("error_code").asInt(res.statusCode()),
                        body.path("description").asText("Telegram xatosi"));
            }
            return body.path("result");
        } catch (TelegramException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TelegramException(0, "to'xtatildi");
        } catch (Exception e) {
            // e.getMessage() da URL (token) bo'lishi mumkin — faqat turini yozamiz
            throw new TelegramException(0, e.getClass().getSimpleName());
        }
    }

    public JsonNode call(String method, Map<String, ?> params) { return call(method, params, 20); }

    public static class TelegramException extends RuntimeException {
        public final int code;
        public TelegramException(int code, String msg) { super(msg); this.code = code; }
    }
}
