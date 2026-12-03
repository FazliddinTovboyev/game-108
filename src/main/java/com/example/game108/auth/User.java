package com.example.game108.auth;

/** Bazadagi foydalanuvchi. O'yinda playerId = "u" + id. */
public record User(long id, Long telegramId, String tgUsername, String displayName,
                   String photoUrl, boolean guest) {

    public String playerId() { return "u" + id; }
}
